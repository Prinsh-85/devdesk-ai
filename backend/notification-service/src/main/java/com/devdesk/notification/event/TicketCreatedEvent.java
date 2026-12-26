package com.devdesk.notification.event;

import java.time.Instant;
import java.util.UUID;

public record TicketCreatedEvent(
        UUID ticketId,
        UUID tenantId,
        String ticketNumber,
        String title,
        String priority,
        String category,
        String status,
        UUID createdBy,
        Instant createdAt
) {
}
