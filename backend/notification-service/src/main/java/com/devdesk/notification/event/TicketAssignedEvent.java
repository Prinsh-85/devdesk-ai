package com.devdesk.notification.event;

import java.time.Instant;
import java.util.UUID;

public record TicketAssignedEvent(
        UUID ticketId,
        UUID tenantId,
        String ticketNumber,
        String title,
        UUID createdBy,
        UUID assignedTo,
        UUID assignedBy,
        Instant assignedAt
) {
}
