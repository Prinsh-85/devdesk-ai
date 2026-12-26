package com.devdesk.ticket.dto;

import com.devdesk.ticket.entity.TicketPriority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateTicketRequest(
        @NotBlank(message = "title is required")
        @Size(max = 200, message = "title must not exceed 200 characters")
        String title,
        @NotBlank(message = "description is required")
        @Size(max = 5000, message = "description must not exceed 5000 characters")
        String description,
        @Size(max = 80, message = "category must not exceed 80 characters")
        String category,
        TicketPriority priority
) {
}
