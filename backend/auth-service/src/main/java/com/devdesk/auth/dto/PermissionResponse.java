package com.devdesk.auth.dto;

import com.devdesk.auth.entity.RoleScope;

import java.util.UUID;

/**
 * Representation of a database permission record.
 */
public record PermissionResponse(
        UUID id,
        String name,
        RoleScope scope,
        String description
) {
}
