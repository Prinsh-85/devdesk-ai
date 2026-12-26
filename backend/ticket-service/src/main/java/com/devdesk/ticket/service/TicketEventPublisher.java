package com.devdesk.ticket.service;

import com.devdesk.ticket.config.TicketKafkaProperties;
import com.devdesk.ticket.entity.Ticket;
import com.devdesk.ticket.entity.TicketComment;
import com.devdesk.ticket.entity.TicketStatus;
import com.devdesk.ticket.event.TicketAssignedEvent;
import com.devdesk.ticket.event.TicketCommentedEvent;
import com.devdesk.ticket.event.TicketCreatedEvent;
import com.devdesk.ticket.event.TicketStatusChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;

/**
 * Publishes tenant-scoped ticket lifecycle events to Apache Kafka.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TicketEventPublisher {

    private static final JsonMapper JSON_MAPPER = JsonMapper.shared();

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TicketKafkaProperties kafkaProperties;

    public void publishTicketCreated(Ticket ticket) {
        sendEvent(
                kafkaProperties.getTicketCreated(),
                ticket.getId().toString(),
                new TicketCreatedEvent(
                        ticket.getId(),
                        ticket.getTenantId(),
                        ticket.getTicketNumber(),
                        ticket.getTitle(),
                        ticket.getPriority().name(),
                        ticket.getCategory(),
                        ticket.getStatus().name(),
                        ticket.getCreatedBy(),
                        ticket.getCreatedAt()
                )
        );
    }

    public void publishTicketAssigned(Ticket ticket, UUID assignedBy) {
        sendEvent(
                kafkaProperties.getTicketAssigned(),
                ticket.getId().toString(),
                new TicketAssignedEvent(
                        ticket.getId(),
                        ticket.getTenantId(),
                        ticket.getTicketNumber(),
                        ticket.getTitle(),
                        ticket.getCreatedBy(),
                        ticket.getAssignedTo(),
                        assignedBy,
                        Instant.now()
                )
        );
    }

    public void publishTicketStatusChanged(Ticket ticket, TicketStatus previousStatus, UUID changedBy) {
        sendEvent(
                kafkaProperties.getTicketStatusChanged(),
                ticket.getId().toString(),
                new TicketStatusChangedEvent(
                        ticket.getId(),
                        ticket.getTenantId(),
                        ticket.getTicketNumber(),
                        ticket.getTitle(),
                        previousStatus.name(),
                        ticket.getStatus().name(),
                        ticket.getCreatedBy(),
                        ticket.getAssignedTo(),
                        changedBy,
                        ticket.getResolvedAt(),
                        Instant.now()
                )
        );
    }

    public void publishTicketCommented(Ticket ticket, TicketComment comment) {
        sendEvent(
                kafkaProperties.getTicketCommented(),
                ticket.getId().toString(),
                new TicketCommentedEvent(
                        ticket.getId(),
                        comment.getId(),
                        ticket.getTenantId(),
                        ticket.getTicketNumber(),
                        ticket.getTitle(),
                        comment.getAuthorId(),
                        ticket.getCreatedBy(),
                        ticket.getAssignedTo(),
                        comment.isInternalNote(),
                        comment.getCreatedAt()
                )
        );
    }

    private void sendEvent(String topic, String key, Object payload) {
        try {
            String json = JSON_MAPPER.writeValueAsString(payload);
            kafkaTemplate.send(topic, key, json)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Failed to publish Kafka event topic='{}', key='{}'", topic, key, ex);
                        } else if (result != null && result.getRecordMetadata() != null) {
                            log.debug("Published Kafka event topic='{}', key='{}', offset={}",
                                    topic, key, result.getRecordMetadata().offset());
                        }
                    });
        } catch (RuntimeException ex) {
            // Do not roll back committed DB changes when Kafka broker is temporarily unavailable.
            log.error("Error dispatching Kafka event topic='{}', key='{}'", topic, key, ex);
        }
    }
}
