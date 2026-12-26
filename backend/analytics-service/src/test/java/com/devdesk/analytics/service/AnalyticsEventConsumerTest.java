package com.devdesk.analytics.service;

import com.devdesk.analytics.event.DocumentUploadedEvent;
import com.devdesk.analytics.event.TicketCreatedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AnalyticsEventConsumerTest {

    @Mock
    private AnalyticsService analyticsService;

    private AnalyticsEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new AnalyticsEventConsumer(analyticsService);
    }

    @Test
    void consumesValidTenantEventsAndIgnoresTenantlessEvents() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();

        consumer.onTicketCreated("""
                {
                  "ticketId": "%s",
                  "tenantId": "%s",
                  "ticketNumber": "TKT-10",
                  "title": "Issue",
                  "priority": "HIGH",
                  "category": "IT",
                  "status": "OPEN",
                  "createdBy": "%s",
                  "createdAt": "2026-12-26T08:00:00Z"
                }
                """.formatted(ticketId, tenantId, UUID.randomUUID()));
        verify(analyticsService).recordTicketCreated(any(TicketCreatedEvent.class));

        consumer.onDocumentUploaded("""
                {
                  "documentId": "%s",
                  "tenantId": "%s",
                  "fileSize": 1024,
                  "contentType": "application/pdf",
                  "uploadedAt": "2026-12-26T08:00:00Z"
                }
                """.formatted(docId, tenantId));
        verify(analyticsService).recordDocumentUploaded(any(DocumentUploadedEvent.class));
    }

    @Test
    void ignoresMalformedOrMissingTenantPayloads() {
        consumer.onTicketCreated("invalid-json");
        consumer.onTicketCreated("{\"ticketId\":\"" + UUID.randomUUID() + "\"}");
        consumer.onDocumentDeleted("{\"documentId\":\"" + UUID.randomUUID() + "\"}");

        verifyNoInteractions(analyticsService);
    }
}
