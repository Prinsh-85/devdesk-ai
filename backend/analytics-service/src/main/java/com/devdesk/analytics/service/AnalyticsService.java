package com.devdesk.analytics.service;

import com.devdesk.analytics.dto.AnalyticsOverviewResponse;
import com.devdesk.analytics.dto.TicketBreakdownResponse;
import com.devdesk.analytics.entity.DocumentMetricRecord;
import com.devdesk.analytics.entity.TicketMetricRecord;
import com.devdesk.analytics.event.DocumentDeletedEvent;
import com.devdesk.analytics.event.DocumentUploadedEvent;
import com.devdesk.analytics.event.TicketAssignedEvent;
import com.devdesk.analytics.event.TicketCreatedEvent;
import com.devdesk.analytics.event.TicketStatusChangedEvent;
import com.devdesk.analytics.repository.DocumentMetricRepository;
import com.devdesk.analytics.repository.TicketMetricRepository;
import com.devdesk.analytics.security.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Aggregates tenant-scoped operational KPIs from ticket and document Kafka events.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private final TicketMetricRepository ticketMetricRepository;
    private final DocumentMetricRepository documentMetricRepository;
    private final AnalyticsCacheService analyticsCacheService;

    @Transactional
    public void recordTicketCreated(TicketCreatedEvent event) {
        if (event == null || event.tenantId() == null || event.ticketId() == null) {
            return;
        }
        TicketMetricRecord record = ticketMetricRepository
                .findByTicketIdAndTenantId(event.ticketId(), event.tenantId())
                .orElseGet(() -> TicketMetricRecord.builder()
                        .ticketId(event.ticketId())
                        .tenantId(event.tenantId())
                        .createdBy(event.createdBy() != null ? event.createdBy() : UUID.randomUUID())
                        .createdAt(event.createdAt() != null ? event.createdAt() : Instant.now())
                        .build());

        record.setPriority(event.priority() != null ? event.priority() : "MEDIUM");
        record.setCategory(event.category() != null ? event.category() : "GENERAL");
        record.setStatus(event.status() != null ? event.status() : "OPEN");
        ticketMetricRepository.save(record);
        analyticsCacheService.evictTenant(event.tenantId());
    }

    @Transactional
    public void recordTicketAssigned(TicketAssignedEvent event) {
        if (event == null || event.tenantId() == null || event.ticketId() == null) {
            return;
        }
        ticketMetricRepository.findByTicketIdAndTenantId(event.ticketId(), event.tenantId())
                .ifPresent(record -> {
                    record.setAssignedTo(event.assignedTo());
                    ticketMetricRepository.save(record);
                    analyticsCacheService.evictTenant(event.tenantId());
                });
    }

    @Transactional
    public void recordTicketStatusChanged(TicketStatusChangedEvent event) {
        if (event == null || event.tenantId() == null || event.ticketId() == null) {
            return;
        }
        ticketMetricRepository.findByTicketIdAndTenantId(event.ticketId(), event.tenantId())
                .ifPresent(record -> {
                    record.setStatus(event.newStatus() != null ? event.newStatus() : record.getStatus());
                    if (event.assignedTo() != null) {
                        record.setAssignedTo(event.assignedTo());
                    }
                    record.setResolvedAt(event.resolvedAt());
                    ticketMetricRepository.save(record);
                    analyticsCacheService.evictTenant(event.tenantId());
                });
    }

    @Transactional
    public void recordDocumentUploaded(DocumentUploadedEvent event) {
        if (event == null || event.tenantId() == null || event.documentId() == null) {
            return;
        }
        DocumentMetricRecord record = documentMetricRepository
                .findByDocumentIdAndTenantId(event.documentId(), event.tenantId())
                .orElseGet(() -> DocumentMetricRecord.builder()
                        .documentId(event.documentId())
                        .tenantId(event.tenantId())
                        .uploadedAt(event.uploadedAt() != null ? event.uploadedAt() : Instant.now())
                        .build());

        record.setContentType(event.contentType());
        record.setFileSize(Math.max(0L, event.fileSize()));
        record.setDeleted(false);
        record.setDeletedAt(null);
        documentMetricRepository.save(record);
        analyticsCacheService.evictTenant(event.tenantId());
    }

    @Transactional
    public void recordDocumentDeleted(DocumentDeletedEvent event) {
        if (event == null || event.tenantId() == null || event.documentId() == null) {
            return;
        }
        documentMetricRepository.findByDocumentIdAndTenantId(event.documentId(), event.tenantId())
                .ifPresent(record -> {
                    record.setDeleted(true);
                    record.setDeletedAt(event.deletedAt() != null ? event.deletedAt() : Instant.now());
                    documentMetricRepository.save(record);
                    analyticsCacheService.evictTenant(event.tenantId());
                });
    }

    @Transactional(readOnly = true)
    public AnalyticsOverviewResponse getOverview(TenantContext context) {
        UUID tenantId = requireTenantId(context);
        AnalyticsOverviewResponse cached = analyticsCacheService.getOverview(tenantId).orElse(null);
        if (cached != null) {
            return cached;
        }
        List<TicketMetricRecord> tickets = ticketMetricRepository.findAllByTenantId(tenantId);
        List<DocumentMetricRecord> activeDocs = documentMetricRepository.findAllByTenantIdAndDeletedFalse(tenantId);

        Map<String, Long> byStatus = new LinkedHashMap<>();
        Map<String, Long> byPriority = new LinkedHashMap<>();
        Map<String, Long> byCategory = new LinkedHashMap<>();

        long open = 0;
        long inProgress = 0;
        long resolved = 0;
        long closed = 0;
        long unassigned = 0;
        double totalResolutionSeconds = 0.0;
        long resolvedDurationCount = 0;

        for (TicketMetricRecord ticket : tickets) {
            String status = ticket.getStatus();
            byStatus.merge(status, 1L, Long::sum);
            byPriority.merge(ticket.getPriority(), 1L, Long::sum);
            byCategory.merge(ticket.getCategory(), 1L, Long::sum);

            switch (status) {
                case "OPEN" -> open++;
                case "IN_PROGRESS", "WAITING_FOR_CUSTOMER" -> inProgress++;
                case "RESOLVED" -> resolved++;
                case "CLOSED" -> closed++;
                default -> { }
            }
            if (ticket.getAssignedTo() == null) {
                unassigned++;
            }
            if (ticket.getResolvedAt() != null && ticket.getCreatedAt() != null
                    && !ticket.getResolvedAt().isBefore(ticket.getCreatedAt())) {
                totalResolutionSeconds += Duration.between(ticket.getCreatedAt(), ticket.getResolvedAt()).toSeconds();
                resolvedDurationCount++;
            }
        }

        double averageResolutionHours = resolvedDurationCount == 0
                ? 0.0
                : Math.round((totalResolutionSeconds / 3600.0 / resolvedDurationCount) * 100.0) / 100.0;

        long totalStorageBytes = activeDocs.stream().mapToLong(DocumentMetricRecord::getFileSize).sum();

        AnalyticsOverviewResponse response = new AnalyticsOverviewResponse(
                tenantId,
                tickets.size(),
                open,
                inProgress,
                resolved,
                closed,
                unassigned,
                averageResolutionHours,
                byStatus,
                byPriority,
                byCategory,
                activeDocs.size(),
                totalStorageBytes,
                Instant.now()
        );
        analyticsCacheService.putOverview(tenantId, response);
        return response;
    }

    @Transactional(readOnly = true)
    public TicketBreakdownResponse getTicketBreakdown(TenantContext context) {
        UUID tenantId = requireTenantId(context);
        TicketBreakdownResponse cached = analyticsCacheService.getBreakdown(tenantId).orElse(null);
        if (cached != null) {
            return cached;
        }
        List<TicketMetricRecord> tickets = ticketMetricRepository.findAllByTenantId(tenantId);

        Map<String, Long> byStatus = new LinkedHashMap<>();
        Map<String, Long> byPriority = new LinkedHashMap<>();
        Map<String, Long> byCategory = new LinkedHashMap<>();
        for (TicketMetricRecord ticket : tickets) {
            byStatus.merge(ticket.getStatus(), 1L, Long::sum);
            byPriority.merge(ticket.getPriority(), 1L, Long::sum);
            byCategory.merge(ticket.getCategory(), 1L, Long::sum);
        }

        TicketBreakdownResponse response = new TicketBreakdownResponse(
                tenantId, tickets.size(), byStatus, byPriority, byCategory);
        analyticsCacheService.putBreakdown(tenantId, response);
        return response;
    }

    private UUID requireTenantId(TenantContext context) {
        if (context == null || context.tenantId() == null) {
            throw new AccessDeniedException("Authenticated tenant context is required");
        }
        return context.tenantId();
    }
}
