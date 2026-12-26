package com.devdesk.rag.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Kafka event consumed from document-service when a document is deleted from SILO.
 */
public record DocumentDeletedEvent(
        UUID documentId,
        UUID tenantId,
        String storageKey,
        Instant deletedAt
) {
}
