package com.devdesk.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateTicketCommentRequest(
        @NotBlank(message = "body is required")
        @Size(max = 4000, message = "body must not exceed 4000 characters")
        String body,
        boolean internalNote
) {
}
