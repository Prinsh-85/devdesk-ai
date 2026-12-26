package com.devdesk.ticket.dto;

import com.devdesk.ticket.entity.TicketComment;

import java.time.Instant;
import java.util.UUID;

public record TicketCommentResponse(
        UUID id,
        UUID ticketId,
        UUID tenantId,
        UUID authorId,
        String authorEmail,
        String body,
        boolean internalNote,
        Instant createdAt
) {

    public static TicketCommentResponse from(TicketComment comment) {
        return new TicketCommentResponse(
                comment.getId(),
                comment.getTicket().getId(),
                comment.getTenantId(),
                comment.getAuthorId(),
                comment.getAuthorEmail(),
                comment.getBody(),
                comment.isInternalNote(),
                comment.getCreatedAt()
        );
    }
}
