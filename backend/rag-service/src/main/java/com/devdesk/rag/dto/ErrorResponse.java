package com.devdesk.rag.dto;

import java.time.Instant;

/**
 * Standard error response payload returned by the RAG service API.
 */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path
) {
}
