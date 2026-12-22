package com.devdesk.rag.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Summary representation of a RAG chat conversation.
 */
public record ChatSessionSummaryResponse(
        UUID id,
        String title,
        Instant createdAt,
        Instant updatedAt
) {
}
