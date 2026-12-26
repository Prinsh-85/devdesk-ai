package com.devdesk.notification.event;

import java.time.Instant;
import java.util.UUID;

public record TicketStatusChangedEvent(
        UUID ticketId,
        UUID tenantId,
        String ticketNumber,
        String title,
        String previousStatus,
        String newStatus,
        UUID createdBy,
        UUID assignedTo,
        UUID changedBy,
        Instant resolvedAt,
        Instant changedAt
) {
}
