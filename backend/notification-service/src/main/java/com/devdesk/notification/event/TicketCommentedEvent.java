package com.devdesk.notification.event;

import java.time.Instant;
import java.util.UUID;

public record TicketCommentedEvent(
        UUID ticketId,
        UUID commentId,
        UUID tenantId,
        String ticketNumber,
        String title,
        UUID authorId,
        UUID createdBy,
        UUID assignedTo,
        boolean internalNote,
        Instant createdAt
) {
}
