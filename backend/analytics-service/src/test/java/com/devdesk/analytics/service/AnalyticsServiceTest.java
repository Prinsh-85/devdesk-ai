package com.devdesk.analytics.service;

import com.devdesk.analytics.dto.AnalyticsOverviewResponse;
import com.devdesk.analytics.entity.DocumentMetricRecord;
import com.devdesk.analytics.entity.TicketMetricRecord;
import com.devdesk.analytics.event.TicketCreatedEvent;
import com.devdesk.analytics.repository.DocumentMetricRepository;
import com.devdesk.analytics.repository.TicketMetricRepository;
import com.devdesk.analytics.security.TenantContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTest {

    private static final UUID TENANT_A = UUID.randomUUID();
    private static final TenantContext ADMIN_A = new TenantContext(
            UUID.randomUUID(), TENANT_A, "acme", Set.of("ADMIN"), Set.of("ANALYTICS_READ"));

    @Mock
    private TicketMetricRepository ticketMetricRepository;

    @Mock
    private DocumentMetricRepository documentMetricRepository;

    @Mock
    private AnalyticsCacheService analyticsCacheService;

    @InjectMocks
    private AnalyticsService analyticsService;

    @Test
    void getOverview_computesTenantScopedMetricsCorrectly() {
        Instant t0 = Instant.parse("2026-12-26T00:00:00Z");
        Instant t2Hours = Instant.parse("2026-12-26T02:00:00Z");

        List<TicketMetricRecord> tickets = List.of(
                TicketMetricRecord.builder()
                        .ticketId(UUID.randomUUID()).tenantId(TENANT_A)
                        .priority("HIGH").category("ACCESS").status("OPEN")
                        .createdBy(UUID.randomUUID()).createdAt(t0).updatedAt(t0).build(),
                TicketMetricRecord.builder()
                        .ticketId(UUID.randomUUID()).tenantId(TENANT_A)
                        .priority("MEDIUM").category("NETWORK").status("RESOLVED")
                        .createdBy(UUID.randomUUID()).assignedTo(UUID.randomUUID())
                        .createdAt(t0).resolvedAt(t2Hours).updatedAt(t2Hours).build()
        );
        List<DocumentMetricRecord> docs = List.of(
                DocumentMetricRecord.builder()
                        .documentId(UUID.randomUUID()).tenantId(TENANT_A)
                        .contentType("application/pdf").fileSize(2048L).deleted(false).uploadedAt(t0).build()
        );

        when(ticketMetricRepository.findAllByTenantId(TENANT_A)).thenReturn(tickets);
        when(documentMetricRepository.findAllByTenantIdAndDeletedFalse(TENANT_A)).thenReturn(docs);

        AnalyticsOverviewResponse overview = analyticsService.getOverview(ADMIN_A);

        assertThat(overview.tenantId()).isEqualTo(TENANT_A);
        assertThat(overview.totalTickets()).isEqualTo(2);
        assertThat(overview.openTickets()).isEqualTo(1);
        assertThat(overview.resolvedTickets()).isEqualTo(1);
        assertThat(overview.unassignedTickets()).isEqualTo(1);
        assertThat(overview.averageResolutionHours()).isEqualTo(2.0);
        assertThat(overview.ticketsByPriority()).containsEntry("HIGH", 1L).containsEntry("MEDIUM", 1L);
        assertThat(overview.activeDocuments()).isEqualTo(1);
        assertThat(overview.totalDocumentStorageBytes()).isEqualTo(2048L);
        verify(analyticsCacheService).putOverview(TENANT_A, overview);
    }

    @Test
    void getOverview_returnsCachedResponseWithoutQueryingDatabase() {
        AnalyticsOverviewResponse cached = new AnalyticsOverviewResponse(
                TENANT_A, 5, 2, 1, 2, 0, 1, 1.5,
                Map.of("OPEN", 2L), Map.of("HIGH", 3L), Map.of("ACCESS", 5L),
                4, 1024L, Instant.now());
        when(analyticsCacheService.getOverview(TENANT_A)).thenReturn(Optional.of(cached));

        AnalyticsOverviewResponse overview = analyticsService.getOverview(ADMIN_A);

        assertThat(overview).isSameAs(cached);
        verifyNoInteractions(ticketMetricRepository, documentMetricRepository);
    }

    @Test
    void recordTicketCreated_upsertsTenantMetricRecord() {
        UUID ticketId = UUID.randomUUID();
        when(ticketMetricRepository.findByTicketIdAndTenantId(ticketId, TENANT_A)).thenReturn(Optional.empty());

        analyticsService.recordTicketCreated(new TicketCreatedEvent(
                ticketId, TENANT_A, "TKT-1", "VPN", "HIGH", "NETWORK", "OPEN", UUID.randomUUID(), Instant.now()));

        verify(ticketMetricRepository).save(any(TicketMetricRecord.class));
        verify(analyticsCacheService).evictTenant(TENANT_A);
    }
}
