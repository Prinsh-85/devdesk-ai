package com.devdesk.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Set;

/**
 * ADMIN request to define a new dynamic company role with database permissions.
 */
public record CreateRoleRequest(
        @NotBlank(message = "Role name is required")
        @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_]{1,62}$",
                message = "Role name must be 2-63 alphanumeric/underscore characters starting with a letter")
        String name,

        @Size(max = 255)
        String description,

        @NotEmpty(message = "At least one permission is required")
        Set<String> permissionNames
) {
}
