package com.devdesk.analytics.service;

import com.devdesk.analytics.event.DocumentDeletedEvent;
import com.devdesk.analytics.event.DocumentUploadedEvent;
import com.devdesk.analytics.event.TicketAssignedEvent;
import com.devdesk.analytics.event.TicketCreatedEvent;
import com.devdesk.analytics.event.TicketStatusChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsEventConsumer {

    private static final JsonMapper JSON_MAPPER = JsonMapper.shared();

    private final AnalyticsService analyticsService;

    @KafkaListener(
            topics = "${devdesk.kafka.topics.ticket-created:devdesk.ticket.created}",
            groupId = "${spring.kafka.consumer.group-id:analytics-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onTicketCreated(String payload) {
        TicketCreatedEvent event = parseEvent(payload, TicketCreatedEvent.class, "ticket-created");
        if (event != null && event.tenantId() != null && event.ticketId() != null) {
            analyticsService.recordTicketCreated(event);
        }
    }

    @KafkaListener(
            topics = "${devdesk.kafka.topics.ticket-assigned:devdesk.ticket.assigned}",
            groupId = "${spring.kafka.consumer.group-id:analytics-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onTicketAssigned(String payload) {
        TicketAssignedEvent event = parseEvent(payload, TicketAssignedEvent.class, "ticket-assigned");
        if (event != null && event.tenantId() != null && event.ticketId() != null) {
            analyticsService.recordTicketAssigned(event);
        }
    }

    @KafkaListener(
            topics = "${devdesk.kafka.topics.ticket-status-changed:devdesk.ticket.status-changed}",
            groupId = "${spring.kafka.consumer.group-id:analytics-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onTicketStatusChanged(String payload) {
        TicketStatusChangedEvent event = parseEvent(payload, TicketStatusChangedEvent.class, "ticket-status-changed");
        if (event != null && event.tenantId() != null && event.ticketId() != null) {
            analyticsService.recordTicketStatusChanged(event);
        }
    }

    @KafkaListener(
            topics = "${devdesk.kafka.topics.document-uploaded:devdesk.document.uploaded}",
            groupId = "${spring.kafka.consumer.group-id:analytics-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onDocumentUploaded(String payload) {
        DocumentUploadedEvent event = parseEvent(payload, DocumentUploadedEvent.class, "document-uploaded");
        if (event != null && event.tenantId() != null && event.documentId() != null) {
            analyticsService.recordDocumentUploaded(event);
        }
    }

    @KafkaListener(
            topics = "${devdesk.kafka.topics.document-deleted:devdesk.document.deleted}",
            groupId = "${spring.kafka.consumer.group-id:analytics-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onDocumentDeleted(String payload) {
        DocumentDeletedEvent event = parseEvent(payload, DocumentDeletedEvent.class, "document-deleted");
        if (event != null && event.tenantId() != null && event.documentId() != null) {
            analyticsService.recordDocumentDeleted(event);
        }
    }

    private <T> T parseEvent(String payload, Class<T> eventType, String label) {
        if (!StringUtils.hasText(payload)) {
            return null;
        }
        try {
            return JSON_MAPPER.readValue(payload, eventType);
        } catch (JacksonException ex) {
            log.error("Failed to deserialize Kafka {} event", label, ex);
            return null;
        }
    }
}
