package com.devdesk.auth.service;

import com.devdesk.auth.dto.TenantRegisterRequest;
import com.devdesk.auth.dto.TenantResponse;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.exception.ConflictException;
import com.devdesk.auth.exception.ResourceNotFoundException;
import com.devdesk.auth.repository.RefreshTokenRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Platform-level governance service restricted to {@code SUPER_ADMIN}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlatformTenantService {

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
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
}
