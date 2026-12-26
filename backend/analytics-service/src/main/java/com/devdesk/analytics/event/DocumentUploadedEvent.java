package com.devdesk.analytics.event;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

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
