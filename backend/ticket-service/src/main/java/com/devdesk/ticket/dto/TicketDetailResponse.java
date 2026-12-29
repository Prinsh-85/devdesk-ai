package com.devdesk.ticket.dto;

import java.util.List;

public record TicketDetailResponse(
        TicketResponse ticket,
        List<TicketCommentResponse> comments,
        List<TicketLinkResponse> links,
        List<TicketAuditLogResponse> auditLogs
) {
    public TicketDetailResponse(TicketResponse ticket, List<TicketCommentResponse> comments) {
        this(ticket, comments, List.of(), List.of());
    }
}
