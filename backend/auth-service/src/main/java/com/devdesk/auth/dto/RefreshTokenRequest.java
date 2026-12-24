package com.devdesk.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request containing an opaque refresh token for rotation or revocation.
 */
public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token is required")
        String refreshToken
) {
}
