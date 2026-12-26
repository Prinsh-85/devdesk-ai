package com.devdesk.analytics.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AnalyticsOverviewResponse(
        UUID tenantId,
        long totalTickets,
        long openTickets,
        long inProgressTickets,
        long resolvedTickets,
        long closedTickets,
        long unassignedTickets,
        double averageResolutionHours,
        Map<String, Long> ticketsByStatus,
        Map<String, Long> ticketsByPriority,
        Map<String, Long> ticketsByCategory,
        long activeDocuments,
        long totalDocumentStorageBytes,
        Instant generatedAt
) {
}
