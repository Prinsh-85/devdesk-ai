package com.devdesk.document.dto;

import com.devdesk.document.entity.Document;

import java.time.Instant;
import java.util.UUID;

/**
 * API response DTO representing stored document metadata.
 */
public record DocumentResponse(
        UUID id,
        String originalFileName,
        String storedFileName,
        String contentType,
        Long fileSize,
        String storageKey,
        Instant uploadedAt
) {

    public static DocumentResponse from(Document document) {
        return new DocumentResponse(
                document.getId(),
                document.getOriginalFileName(),
                document.getStoredFileName(),
                document.getContentType(),
                document.getFileSize(),
                document.getStorageKey(),
                document.getUploadedAt()
        );
    }
}
