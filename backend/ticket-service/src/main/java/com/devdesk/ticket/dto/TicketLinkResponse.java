package com.devdesk.ticket.dto;

import com.devdesk.ticket.entity.Ticket;
import com.devdesk.ticket.entity.TicketLink;
import com.devdesk.ticket.entity.TicketRelationshipType;
import com.devdesk.ticket.entity.TicketStatus;

import java.time.Instant;
import java.util.UUID;

public record TicketLinkResponse(
        UUID id,
        TicketRelationshipType relationshipType,
        String direction,
        UUID linkedTicketId,
        String linkedTicketNumber,
        String linkedTicketTitle,
        TicketStatus linkedTicketStatus,
        UUID createdBy,
        Instant createdAt
) {

    public static TicketLinkResponse fromPerspective(TicketLink link, UUID viewingTicketId) {
        boolean outgoing = link.getSourceTicket().getId().equals(viewingTicketId);
        Ticket other = outgoing ? link.getTargetTicket() : link.getSourceTicket();
        return new TicketLinkResponse(
                link.getId(),
                link.getRelationshipType(),
                outgoing ? "OUTGOING" : "INCOMING",
                other.getId(),
                other.getTicketNumber(),
                other.getTitle(),
                other.getStatus(),
                link.getCreatedBy(),
                link.getCreatedAt()
        );
    }
}
