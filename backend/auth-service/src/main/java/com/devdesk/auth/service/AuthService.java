package com.devdesk.auth.service;

import com.devdesk.auth.dto.AuthTokenResponse;
import com.devdesk.auth.dto.LoginRequest;
import com.devdesk.auth.dto.RefreshTokenRequest;
import com.devdesk.auth.dto.RegisterRequest;
import com.devdesk.auth.dto.TenantRegisterRequest;
import com.devdesk.auth.dto.TokenStateResponse;
import com.devdesk.auth.dto.UserSummaryResponse;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.exception.ConflictException;
import com.devdesk.auth.exception.InvalidRequestException;
import com.devdesk.auth.exception.ResourceNotFoundException;
import com.devdesk.auth.repository.RoleRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import com.devdesk.auth.security.AuthenticatedPrincipal;
import com.devdesk.auth.security.JwtTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Handles SaaS tenant onboarding, employee registration, BCrypt login, RS256 token issuance,
 * refresh token rotation/revocation, and token-state verification.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final TenantRepository tenantRepository;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final TenantRoleBootstrapService roleBootstrapService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokenService;
    private final AuthMapper authMapper;
    private final TokenStateCacheService tokenStateCacheService;

    /**
     * Onboards a new company tenant, provisions its default roles, and creates its initial ADMIN user.
     */
    @Transactional
    public AuthTokenResponse registerTenant(TenantRegisterRequest request) {
        String normalizedSlug = request.companySlug().trim().toLowerCase(Locale.ROOT);
        String normalizedEmail = request.adminEmail().trim().toLowerCase(Locale.ROOT);

        if (AuthDataSeeder.PLATFORM_TENANT_SLUG.equals(normalizedSlug)) {
            throw new ConflictException("Tenant slug 'platform' is reserved");
        }
        if (tenantRepository.existsBySlugIgnoreCase(normalizedSlug)) {
            throw new ConflictException("Tenant slug already exists: " + normalizedSlug);
        }
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("Email is already registered: " + normalizedEmail);
        }

        Tenant tenant = tenantRepository.save(Tenant.builder()
                .name(request.companyName().trim())
                .slug(normalizedSlug)
                .status(TenantStatus.ACTIVE)
                .systemPlatform(false)
                .build());

        List<Role> starterRoles = roleBootstrapService.provisionDefaultTenantRoles(tenant.getId());
        Role adminRole = starterRoles.stream()
                .filter(role -> TenantRoleBootstrapService.ROLE_ADMIN.equals(role.getName()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("ADMIN role failed to provision"));

        User adminUser = userRepository.save(User.builder()
                .tenantId(tenant.getId())
                .fullName(request.adminFullName().trim())
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.adminPassword()))
                .enabled(true)
                .tokenVersion(0L)
                .roles(Set.of(adminRole))
                .build());

        log.info("Onboarded new tenant slug='{}', tenantId='{}', adminUserId='{}'",
                tenant.getSlug(), tenant.getId(), adminUser.getId());

        return issueTokens(adminUser, tenant);
    }

    /**
     * Registers a standard EMPLOYEE inside an existing active tenant.
     */
    @Transactional
    public AuthTokenResponse registerUser(RegisterRequest request) {
        String normalizedSlug = request.tenantSlug().trim().toLowerCase(Locale.ROOT);
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);

        Tenant tenant = tenantRepository.findBySlugIgnoreCase(normalizedSlug)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found for slug: " + normalizedSlug));

        if (tenant.isSystemPlatform()) {
            throw new InvalidRequestException("Self-registration is not allowed in the platform tenant");
        }
        if (tenant.getStatus() != TenantStatus.ACTIVE) {
            throw new InvalidRequestException("Tenant is not active for registration");
        }
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("Email is already registered");
        }

        Role employeeRole = roleRepository
                .findByTenantIdAndNameIgnoreCase(tenant.getId(), TenantRoleBootstrapService.ROLE_EMPLOYEE)
                .filter(Role::isActive)
                .orElseThrow(() -> new IllegalStateException(
                        "Default EMPLOYEE role is unavailable for tenant: " + tenant.getSlug()));

        User user = userRepository.save(User.builder()
                .tenantId(tenant.getId())
                .fullName(request.fullName().trim())
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.password()))
                .enabled(true)
                .tokenVersion(0L)
                .roles(Set.of(employeeRole))
                .build());

        log.info("Registered userId='{}' in tenantId='{}' with EMPLOYEE role", user.getId(), tenant.getId());
        return issueTokens(user, tenant);
    }

    /**
     * Authenticates user credentials with BCrypt and issues RS256 access + refresh tokens.
     */
    @Transactional
    public AuthTokenResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid email or password");
        }
        if (!user.isEnabled()) {
            throw new BadCredentialsException("User account is disabled");
        }

        Tenant tenant = tenantRepository.findById(user.getTenantId())
                .orElseThrow(() -> new BadCredentialsException("Tenant account not found"));
        if (tenant.getStatus() != TenantStatus.ACTIVE) {
            throw new BadCredentialsException("Tenant account is not active");
        }

        boolean hasActiveRole = user.getRoles().stream().anyMatch(Role::isActive);
        if (!hasActiveRole) {
            throw new BadCredentialsException("User has no active roles assigned");
        }

        log.info("Authenticated userId='{}' in tenantId='{}'", user.getId(), tenant.getId());
        return issueTokens(user, tenant);
    }

    /**
     * Rotates a valid refresh token and returns a fresh RS256 access + refresh token pair.
     */
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthTokenResponse refresh(RefreshTokenRequest request) {
        RefreshTokenService.RotatedRefreshResult rotated = refreshTokenService.rotate(request.refreshToken());
        tokenStateCacheService.evictUser(rotated.user().getId());
        String accessToken = jwtTokenService.generateAccessToken(rotated.user(), rotated.tenant());
        return new AuthTokenResponse(
                "Bearer",
                accessToken,
                jwtTokenService.getAccessTokenTtlSeconds(),
                rotated.newRawRefreshToken(),
                authMapper.toUserSummary(rotated.user(), rotated.tenant())
        );
    }

    /**
     * Revokes the submitted refresh token on logout.
     */
    @Transactional
    public void logout(RefreshTokenRequest request) {
        refreshTokenService.revokeToken(request.refreshToken());
    }

    /**
     * Revokes all refresh tokens and invalidates all active access tokens for the caller.
     */
    @Transactional
    public void logoutAll(AuthenticatedPrincipal principal) {
        User user = userRepository.findByIdAndTenantId(principal.userId(), principal.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user.getId());
        tokenStateCacheService.evictUser(user.getId());
        log.info("Revoked all sessions and bumped tokenVersion for userId='{}'", user.getId());
    }

    @Transactional(readOnly = true)
    public UserSummaryResponse getCurrentUser(AuthenticatedPrincipal principal) {
        User user = userRepository.findByIdAndTenantId(principal.userId(), principal.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Tenant tenant = tenantRepository.findById(principal.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        return authMapper.toUserSummary(user, tenant);
    }

    @Transactional(readOnly = true)
    public TokenStateResponse getTokenState(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Tenant tenant = tenantRepository.findById(user.getTenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        return new TokenStateResponse(
                user.getId(),
                user.getTenantId(),
                user.isEnabled(),
                tenant.getStatus() == TenantStatus.ACTIVE,
                user.getTokenVersion()
        );
    }

    private AuthTokenResponse issueTokens(User user, Tenant tenant) {
        tokenStateCacheService.evictUser(user.getId());
        String accessToken = jwtTokenService.generateAccessToken(user, tenant);
        RefreshTokenService.IssuedRefreshToken issuedRefresh = refreshTokenService.issueNewToken(user);
        return new AuthTokenResponse(
                "Bearer",
                accessToken,
                jwtTokenService.getAccessTokenTtlSeconds(),
                issuedRefresh.rawToken(),
                authMapper.toUserSummary(user, tenant)
        );
    }
}
