package com.devdesk.auth.dto;

import java.time.Instant;

/**
 * Standard JSON error payload returned by auth-service.
 */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path
) {
}
