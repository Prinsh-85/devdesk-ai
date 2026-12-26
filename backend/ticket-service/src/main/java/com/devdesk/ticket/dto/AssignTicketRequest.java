package com.devdesk.ticket.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record AssignTicketRequest(
        @NotNull(message = "assignedTo is required")
        UUID assignedTo
) {
}
