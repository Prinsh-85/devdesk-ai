package com.devdesk.auth.service;

import com.devdesk.auth.config.AuthJwtProperties;
import com.devdesk.auth.dto.CreatePlatformAdminRequest;
import com.devdesk.auth.dto.PermissionResponse;
import com.devdesk.auth.dto.PlatformAnalyticsResponse;
import com.devdesk.auth.dto.PlatformSettingsResponse;
import com.devdesk.auth.dto.TenantRegisterRequest;
import com.devdesk.auth.dto.TenantResponse;
import com.devdesk.auth.dto.UserSummaryResponse;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.RoleScope;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.exception.ConflictException;
import com.devdesk.auth.exception.ResourceNotFoundException;
import com.devdesk.auth.repository.PermissionRepository;
import com.devdesk.auth.repository.RefreshTokenRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Platform-level governance service restricted strictly to {@code SUPER_ADMIN}.
 * Never queries or exposes customer company employees, documents, AI chats, or tickets.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlatformTenantService {

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PermissionRepository permissionRepository;
    private final TenantRoleBootstrapService roleBootstrapService;
    private final PasswordEncoder passwordEncoder;
    private final AuthJwtProperties jwtProperties;
    private final AuthService authService;
    private final AuthMapper authMapper;
    private final TokenStateCacheService tokenStateCacheService;

    @Transactional(readOnly = true)
    public List<TenantResponse> listTenants() {
        return tenantRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(authMapper::toTenantResponse)
                .toList();
    }

    @Transactional
    public TenantResponse createTenant(TenantRegisterRequest request) {
        UUID tenantId = authService.registerTenant(request).user().tenantId();
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Created tenant not found"));
        return authMapper.toTenantResponse(tenant);
    }

    @Transactional
    public TenantResponse updateTenantStatus(UUID tenantId, TenantStatus status) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantId));

        if (tenant.isSystemPlatform() && status != TenantStatus.ACTIVE) {
            throw new ConflictException("The internal platform tenant cannot be suspended or deactivated");
        }

        tenant.setStatus(status);
        Tenant saved = tenantRepository.save(tenant);

        if (status != TenantStatus.ACTIVE) {
            Instant now = Instant.now();
            userRepository.incrementTokenVersionForTenant(tenantId, now);
            refreshTokenRepository.revokeAllActiveByTenantId(tenantId, now);
            log.info("Revoked all active tokens for tenantId='{}' due to status={}", tenantId, status);
        }
        tokenStateCacheService.evictUsers(userRepository.findUserIdsByTenantId(tenantId));

        return authMapper.toTenantResponse(saved);
    }

    @Transactional(readOnly = true)
    public PlatformAnalyticsResponse getPlatformAnalytics() {
        Tenant platformTenant = requirePlatformTenant();
        long totalCompanies = tenantRepository.countBySystemPlatformFalse();
        long activeCompanies = tenantRepository.countBySystemPlatformFalseAndStatus(TenantStatus.ACTIVE);
        long suspendedCompanies = tenantRepository.countBySystemPlatformFalseAndStatus(TenantStatus.SUSPENDED);
        long totalCompanyUsersCount = userRepository.countCustomerTenantUsers();
        long totalPlatformOperators = userRepository.countByTenantIdAndEnabledTrue(platformTenant.getId());

        return new PlatformAnalyticsResponse(
                totalCompanies,
                activeCompanies,
                suspendedCompanies,
                totalCompanyUsersCount,
                totalPlatformOperators,
                Instant.now()
        );
    }

    @Transactional(readOnly = true)
    public PlatformSettingsResponse getPlatformSettings() {
        Tenant platformTenant = requirePlatformTenant();
        List<PermissionResponse> platformPermissions = permissionRepository.findByScopeOrderByNameAsc(RoleScope.PLATFORM)
                .stream()
                .map(authMapper::toPermissionResponse)
                .toList();

        return new PlatformSettingsResponse(
                platformTenant.getSlug(),
                jwtProperties.getIssuer(),
                "RS256",
                jwtProperties.getAccessTokenTtl().toSeconds(),
                jwtProperties.getRefreshTokenTtl().toSeconds(),
                true,
                "SHARED_DB_SERVICE_SCHEMAS_TENANT_ID",
                platformPermissions
        );
    }

    @Transactional(readOnly = true)
    public List<UserSummaryResponse> listPlatformAdmins() {
        Tenant platformTenant = requirePlatformTenant();
        return userRepository.findByTenantIdOrderByCreatedAtDesc(platformTenant.getId()).stream()
                .map(user -> authMapper.toUserSummary(user, platformTenant))
                .toList();
    }

    @Transactional
    public UserSummaryResponse createPlatformAdmin(CreatePlatformAdminRequest request) {
        Tenant platformTenant = requirePlatformTenant();
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email already exists");
        }

        Role superAdminRole = roleBootstrapService.ensurePlatformSuperAdminRole();
        User saved = userRepository.save(User.builder()
                .tenantId(platformTenant.getId())
                .fullName(request.fullName().trim())
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.password()))
                .enabled(true)
                .tokenVersion(0L)
                .roles(Set.of(superAdminRole))
                .build());

        log.info("Provisioned new SUPER_ADMIN operator userId='{}' inside platform tenant", saved.getId());
        return authMapper.toUserSummary(saved, platformTenant);
    }

    @Transactional
    public UserSummaryResponse updatePlatformAdminStatus(UUID targetUserId, UUID actingUserId, boolean enabled) {
        if (!enabled && targetUserId.equals(actingUserId)) {
            throw new ConflictException("Platform super administrators cannot disable their own account");
        }

        Tenant platformTenant = requirePlatformTenant();
        // Enforce strict lookup inside platformTenant only so customer company users are unreachable.
        User target = userRepository.findByIdAndTenantId(targetUserId, platformTenant.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Platform operator not found: " + targetUserId));

        if (!enabled && target.isEnabled()) {
            long activeOperators = userRepository.countByTenantIdAndEnabledTrue(platformTenant.getId());
            if (activeOperators <= 1) {
                throw new ConflictException("Cannot disable the last active SUPER_ADMIN operator");
            }
        }

        target.setEnabled(enabled);
        target.setTokenVersion(target.getTokenVersion() + 1);
        User saved = userRepository.save(target);
        if (!enabled) {
            refreshTokenRepository.revokeAllActiveByUserId(saved.getId(), Instant.now());
        }
        tokenStateCacheService.evictUser(saved.getId());

        log.info("Updated SUPER_ADMIN enabled={} for platformUserId='{}'; tokenVersion={}",
                enabled, saved.getId(), saved.getTokenVersion());
        return authMapper.toUserSummary(saved, platformTenant);
    }

    private Tenant requirePlatformTenant() {
        return tenantRepository.findFirstBySystemPlatformTrue()
                .orElseThrow(() -> new ResourceNotFoundException("Internal platform tenant is not initialized"));
    }
}
