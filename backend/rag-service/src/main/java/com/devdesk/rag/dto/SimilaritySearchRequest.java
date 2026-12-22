package com.devdesk.rag.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

/**
 * Request payload for performing semantic similarity search over stored document chunks.
 */
public record SimilaritySearchRequest(
        @NotBlank(message = "Search query must not be blank")
        String query,

        @Min(value = 1, message = "topK must be at least 1")
        Integer topK,

        UUID documentId
) {
}
