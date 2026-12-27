package com.devdesk.ticket.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record AssignTicketRequest(
        @NotNull(message = "assignedTo is required")
        UUID assignedTo,

        @Size(max = 150, message = "assignedToName must not exceed 150 characters")
        String assignedToName
) {
    public AssignTicketRequest(UUID assignedTo) {
        this(assignedTo, null);
    }
}
