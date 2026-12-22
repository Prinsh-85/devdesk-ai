package com.devdesk.rag.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response returned after executing grounded RAG question answering.
 */
public record ChatAnswerResponse(
        UUID sessionId,
        UUID messageId,
        String question,
        String answer,
        String model,
        boolean grounded,
        List<CitationResponse> citations,
        Instant createdAt
) {
}
