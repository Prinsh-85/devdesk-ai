package com.devdesk.ticket.dto;

import com.devdesk.ticket.entity.TicketAuditLog;

import java.time.Instant;
import java.util.UUID;

public record TicketAuditLogResponse(
        UUID id,
        String action,
        UUID actorId,
        String actorEmail,
        String details,
        Instant createdAt
) {

    public static TicketAuditLogResponse from(TicketAuditLog logEntry) {
        return new TicketAuditLogResponse(
                logEntry.getId(),
                logEntry.getAction(),
                logEntry.getActorId(),
                logEntry.getActorEmail(),
                logEntry.getDetails(),
                logEntry.getCreatedAt()
        );
    }
}
