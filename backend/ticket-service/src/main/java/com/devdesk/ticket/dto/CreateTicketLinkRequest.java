package com.devdesk.ticket.dto;

import com.devdesk.ticket.entity.TicketRelationshipType;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateTicketLinkRequest(
        @NotNull(message = "targetTicketId is required")
        UUID targetTicketId,
        @NotNull(message = "relationshipType is required")
        TicketRelationshipType relationshipType
) {
}
