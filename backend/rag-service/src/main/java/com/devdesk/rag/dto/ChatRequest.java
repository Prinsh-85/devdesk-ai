package com.devdesk.rag.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

/**
 * Request payload for asking a grounded RAG question against indexed company documents.
 */
public record ChatRequest(
        @NotBlank(message = "Question must not be blank")
        String question,
        UUID sessionId,
        Integer topK,
        UUID documentId
) {
}
