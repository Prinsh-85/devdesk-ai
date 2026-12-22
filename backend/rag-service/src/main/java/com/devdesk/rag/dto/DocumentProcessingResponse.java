package com.devdesk.rag.dto;

import java.util.List;
import java.util.UUID;

/**
 * Summary response returned after extracting and chunking a document.
 */
public record DocumentProcessingResponse(
        UUID documentId,
        String originalFileName,
        String fileType,
        int totalPages,
        int totalChunks,
        int chunkSize,
        int chunkOverlap,
        List<DocumentChunkResponse> chunks
) {
}
