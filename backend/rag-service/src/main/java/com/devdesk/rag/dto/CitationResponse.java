package com.devdesk.rag.dto;

import java.util.UUID;

/**
 * Source citation referencing a document chunk that supported an AI response.
 */
public record CitationResponse(
        UUID documentId,
        String originalFileName,
        Integer pageNumber,
        Integer chunkIndex,
        Double score,
        String excerpt
) {
}
