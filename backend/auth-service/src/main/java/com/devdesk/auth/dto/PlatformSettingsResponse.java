package com.devdesk.auth.dto;

import java.util.List;

/**
 * Non-secret platform security and governance summary for {@code SUPER_ADMIN}.
 */
public record PlatformSettingsResponse(
        String platformTenantSlug,
        String jwtIssuer,
        String jwtSigningAlgorithm,
        long accessTokenTtlSeconds,
        long refreshTokenTtlSeconds,
        boolean dynamicRbacEnabled,
        String tenantIsolationModel,
        List<PermissionResponse> platformPermissions
) {
}
