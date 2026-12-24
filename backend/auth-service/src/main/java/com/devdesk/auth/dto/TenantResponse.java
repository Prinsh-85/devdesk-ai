package com.devdesk.auth.dto;

import com.devdesk.auth.entity.TenantStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Summary representation of a company tenant.
 */
public record TenantResponse(
        UUID id,
        String name,
        String slug,
        TenantStatus status,
        boolean systemPlatform,
        Instant createdAt,
        Instant updatedAt
) {
}
