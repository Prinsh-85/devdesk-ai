package com.devdesk.ticket.dto;

import java.util.List;

public record TicketDetailResponse(
        TicketResponse ticket,
        List<TicketCommentResponse> comments
) {
}
