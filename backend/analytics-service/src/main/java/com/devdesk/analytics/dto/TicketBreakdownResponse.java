package com.devdesk.analytics.dto;

import java.util.Map;
import java.util.UUID;

public record TicketBreakdownResponse(
        UUID tenantId,
        long totalTickets,
        Map<String, Long> byStatus,
        Map<String, Long> byPriority,
        Map<String, Long> byCategory
) {
}
