package com.devdesk.auth.dto;

/**
 * Access + refresh token response issued on login, registration, and token rotation.
 */
public record AuthTokenResponse(
        String tokenType,
        String accessToken,
        long expiresInSeconds,
        String refreshToken,
        UserSummaryResponse user
) {
}
