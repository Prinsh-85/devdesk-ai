package com.devdesk.auth.dto;

import com.devdesk.auth.entity.TenantStatus;
import jakarta.validation.constraints.NotNull;

/**
 * SUPER_ADMIN request to change a tenant's operational status.
 */
public record UpdateTenantStatusRequest(
        @NotNull(message = "Tenant status is required")
        TenantStatus status
) {
}
