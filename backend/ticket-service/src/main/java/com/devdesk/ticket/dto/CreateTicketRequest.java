package com.devdesk.ticket.dto;

import com.devdesk.ticket.entity.TicketPriority;
import com.devdesk.ticket.entity.TicketRelationshipType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateTicketRequest(
        @NotBlank(message = "title is required")
        @Size(max = 200, message = "title must not exceed 200 characters")
        String title,
        @NotBlank(message = "description is required")
        @Size(max = 5000, message = "description must not exceed 5000 characters")
        String description,
        @Size(max = 80, message = "category must not exceed 80 characters")
        String category,
        TicketPriority priority,
        UUID relatedTicketId,
        TicketRelationshipType relationshipType
) {
    public CreateTicketRequest(String title, String description, String category, TicketPriority priority) {
        this(title, description, category, priority, null, null);
    }
}
