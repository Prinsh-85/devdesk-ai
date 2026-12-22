package com.devdesk.rag.dto;

import java.util.Map;
import java.util.UUID;

/**
 * Search result DTO representing a semantically similar chunk retrieved from pgvector.
 */
public record SimilarChunkResponse(
        String id,
        UUID documentId,
        String originalFileName,
        Integer pageNumber,
        Integer chunkIndex,
        String content,
        Double score,
        Map<String, Object> metadata
) {
}
