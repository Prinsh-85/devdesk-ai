package com.devdesk.rag.dto;

import com.devdesk.rag.entity.ChatRole;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Single persisted chat message returned in conversation history or feedback updates.
 */
public record ChatMessageResponse(
        UUID id,
        ChatRole role,
        String content,
        String model,
        Integer feedback,
        List<CitationResponse> citations,
        Instant createdAt
) {
}
