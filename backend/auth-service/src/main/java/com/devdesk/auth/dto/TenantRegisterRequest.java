package com.devdesk.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Self-service SaaS company onboarding payload creating a tenant and initial ADMIN account.
 */
public record TenantRegisterRequest(
        @NotBlank(message = "Company name is required")
        @Size(max = 150, message = "Company name must not exceed 150 characters")
        String companyName,

        @NotBlank(message = "Company slug is required")
        @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$",
                message = "Company slug must be 3-64 lowercase alphanumeric characters or hyphens")
        String companySlug,

        @NotBlank(message = "Admin full name is required")
        @Size(max = 150)
        String adminFullName,

        @NotBlank(message = "Admin email is required")
        @Email(message = "Admin email must be valid")
        String adminEmail,

        @NotBlank(message = "Admin password is required")
        @Size(min = 8, max = 100, message = "Password must be between 8 and 100 characters")
        String adminPassword
) {
}
