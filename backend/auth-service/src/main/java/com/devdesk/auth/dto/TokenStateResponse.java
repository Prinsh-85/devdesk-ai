package com.devdesk.auth.dto;

import java.util.UUID;

/**
 * Minimal non-PII security state used by API Gateway and services to enforce immediate
 * token invalidation when user roles, permissions, account status, or tenant status change.
 */
public record TokenStateResponse(
        UUID userId,
        UUID tenantId,
        boolean enabled,
        boolean tenantActive,
        long tokenVersion
) {
}
