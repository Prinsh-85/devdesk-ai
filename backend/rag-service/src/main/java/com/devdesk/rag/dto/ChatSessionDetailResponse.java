package com.devdesk.rag.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Full chat session payload including ordered messages and their source citations.
 */
public record ChatSessionDetailResponse(
        UUID id,
        String title,
        List<ChatMessageResponse> messages,
        Instant createdAt,
        Instant updatedAt
) {
}
