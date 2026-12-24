package com.devdesk.auth.dto;

import com.devdesk.auth.entity.RoleScope;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Representation of a database-driven dynamic role and its attached permission names.
 */
public record RoleResponse(
        UUID id,
        UUID tenantId,
        String name,
        RoleScope scope,
        String description,
        boolean active,
        boolean systemProtected,
        List<String> permissions,
        Instant createdAt,
        Instant updatedAt
) {
}
