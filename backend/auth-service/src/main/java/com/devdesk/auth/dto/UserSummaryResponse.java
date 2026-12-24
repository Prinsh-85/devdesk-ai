package com.devdesk.auth.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Authenticated user summary returned alongside tokens and in user management APIs.
 */
public record UserSummaryResponse(
        UUID id,
        UUID tenantId,
        String tenantSlug,
        String fullName,
        String email,
        boolean enabled,
        long tokenVersion,
        List<String> roles,
        List<String> permissions,
        Instant createdAt
) {
}
