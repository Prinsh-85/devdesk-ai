package com.devdesk.document.dto;

import java.time.Instant;

/**
 * Standard error payload returned by the document service API.
 */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path
) {
}
