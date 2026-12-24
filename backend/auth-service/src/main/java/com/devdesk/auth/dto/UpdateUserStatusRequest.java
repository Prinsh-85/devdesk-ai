package com.devdesk.auth.dto;

import jakarta.validation.constraints.NotNull;

/**
 * ADMIN request to enable or disable a user account within the caller's tenant.
 */
public record UpdateUserStatusRequest(
        @NotNull(message = "enabled flag is required")
        Boolean enabled
) {
}
