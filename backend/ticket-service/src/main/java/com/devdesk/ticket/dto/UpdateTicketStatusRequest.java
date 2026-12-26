package com.devdesk.ticket.dto;

import com.devdesk.ticket.entity.TicketStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateTicketStatusRequest(
        @NotNull(message = "status is required")
        TicketStatus status,
        @Size(max = 3000, message = "resolutionNote must not exceed 3000 characters")
        String resolutionNote
) {
}
