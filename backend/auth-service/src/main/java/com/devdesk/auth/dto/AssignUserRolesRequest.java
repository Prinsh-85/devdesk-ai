package com.devdesk.auth.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.Set;
import java.util.UUID;

/**
 * ADMIN request to replace a user's active role assignments within the same tenant.
 */
public record AssignUserRolesRequest(
        @NotEmpty(message = "At least one roleId is required")
        Set<UUID> roleIds
) {
}
