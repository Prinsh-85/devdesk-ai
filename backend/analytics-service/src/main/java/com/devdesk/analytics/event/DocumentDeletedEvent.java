package com.devdesk.analytics.event;

import java.time.Instant;
import java.util.UUID;

public record DocumentDeletedEvent(
        UUID documentId,
        UUID tenantId,
        String storageKey,
        Instant deletedAt
) {
}
