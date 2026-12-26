package com.devdesk.document.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Kafka event emitted after a document is deleted from SILO and PostgreSQL.
 */
public record DocumentDeletedEvent(
        UUID documentId,
        UUID tenantId,
        String storageKey,
        Instant deletedAt
) {
}
