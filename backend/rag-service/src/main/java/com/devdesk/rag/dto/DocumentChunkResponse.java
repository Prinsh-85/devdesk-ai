package com.devdesk.rag.dto;

import com.devdesk.rag.entity.DocumentChunk;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * API DTO representing a persisted document chunk and its citation metadata.
 */
public record DocumentChunkResponse(
        UUID id,
        UUID documentId,
        String originalFileName,
        Integer pageNumber,
        Integer chunkIndex,
        String content,
        Map<String, Object> metadata,
        Instant createdAt
) {

    public static DocumentChunkResponse from(DocumentChunk chunk) {
        Map<String, Object> metadata = Map.of(
                "documentId", chunk.getDocumentId(),
                "originalFileName", chunk.getOriginalFileName(),
                "pageNumber", chunk.getPageNumber(),
                "chunkIndex", chunk.getChunkIndex()
        );
        return new DocumentChunkResponse(
                chunk.getId(),
                chunk.getDocumentId(),
                chunk.getOriginalFileName(),
                chunk.getPageNumber(),
                chunk.getChunkIndex(),
                chunk.getContent(),
                metadata,
                chunk.getCreatedAt()
        );
    }
}
