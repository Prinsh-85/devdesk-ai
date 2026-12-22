package com.devdesk.document.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Kafka event emitted after a document is uploaded to SILO and persisted in PostgreSQL.
 */
public record DocumentUploadedEvent(
        UUID documentId,
        String originalFileName,
        String storedFileName,
        String contentType,
        long fileSize,
        String bucket,
        String storageKey,
        Instant uploadedAt
) {
}
