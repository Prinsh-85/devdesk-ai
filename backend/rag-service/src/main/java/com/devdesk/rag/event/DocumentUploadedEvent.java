package com.devdesk.rag.event;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Kafka event consumed from document-service when a new document is uploaded to SILO.
 */
public record DocumentUploadedEvent(
        UUID documentId,
        UUID tenantId,
        UUID uploadedBy,
        Set<String> allowedRoles,
        String originalFileName,
        String storedFileName,
        String contentType,
        long fileSize,
        String bucket,
        String storageKey,
        Instant uploadedAt
) {
}
