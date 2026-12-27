package com.devdesk.ticket.dto;

import com.devdesk.ticket.entity.Ticket;
import com.devdesk.ticket.entity.TicketPriority;
import com.devdesk.ticket.entity.TicketStatus;

import java.time.Instant;
import java.util.UUID;

public record TicketResponse(
        UUID id,
        UUID tenantId,
        String ticketNumber,
        String title,
        String description,
        String category,
        TicketPriority priority,
        TicketStatus status,
        UUID createdBy,
        UUID assignedTo,
        String assignedToName,
        String resolutionNote,
        Instant resolvedAt,
        Instant createdAt,
        Instant updatedAt
) {

    public static TicketResponse from(Ticket ticket) {
        return new TicketResponse(
                ticket.getId(),
                ticket.getTenantId(),
                ticket.getTicketNumber(),
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getCategory(),
                ticket.getPriority(),
                ticket.getStatus(),
                ticket.getCreatedBy(),
                ticket.getAssignedTo(),
                ticket.getAssignedToName(),
                ticket.getResolutionNote(),
                ticket.getResolvedAt(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt()
        );
    }
}
