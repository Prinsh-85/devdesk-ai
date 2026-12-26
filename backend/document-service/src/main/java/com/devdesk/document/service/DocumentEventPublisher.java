package com.devdesk.document.service;

import com.devdesk.document.config.DocumentKafkaProperties;
import com.devdesk.document.entity.Document;
import com.devdesk.document.event.DocumentDeletedEvent;
import com.devdesk.document.event.DocumentUploadedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Set;

/**
 * Publishes document upload and deletion events to Apache Kafka so downstream services
 * such as rag-service can ingest or purge vectors asynchronously.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentEventPublisher {

    private static final JsonMapper JSON_MAPPER = JsonMapper.shared();

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final DocumentKafkaProperties kafkaProperties;

    /**
     * Emits a {@link DocumentUploadedEvent} keyed by documentId.
     */
    public void publishDocumentUploaded(Document document, String bucket) {
        DocumentUploadedEvent event = new DocumentUploadedEvent(
                document.getId(),
                document.getTenantId(),
                document.getUploadedBy(),
                document.getAllowedRoles() != null ? Set.copyOf(document.getAllowedRoles()) : Set.of(),
                document.getOriginalFileName(),
                document.getStoredFileName(),
                document.getContentType(),
                document.getFileSize(),
                bucket,
                document.getStorageKey(),
                document.getUploadedAt()
        );
        sendEvent(kafkaProperties.getDocumentUploaded(), document.getId().toString(), event);
    }

    /**
     * Emits a {@link DocumentDeletedEvent} keyed by documentId.
     */
    public void publishDocumentDeleted(Document document) {
        DocumentDeletedEvent event = new DocumentDeletedEvent(
                document.getId(),
                document.getTenantId(),
                document.getStorageKey(),
                Instant.now()
        );
        sendEvent(kafkaProperties.getDocumentDeleted(), document.getId().toString(), event);
    }

    private void sendEvent(String topic, String key, Object payload) {
        try {
            String json = JSON_MAPPER.writeValueAsString(payload);
            kafkaTemplate.send(topic, key, json)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Failed to publish Kafka event topic='{}', key='{}'", topic, key, ex);
                        } else if (result != null && result.getRecordMetadata() != null) {
                            log.info("Published Kafka event topic='{}', key='{}', partition={}, offset={}",
                                    topic,
                                    key,
                                    result.getRecordMetadata().partition(),
                                    result.getRecordMetadata().offset());
                        }
                    });
        } catch (RuntimeException ex) {
            // Do not roll back already-committed S3/DB changes when the broker is temporarily unreachable.
            log.error("Error dispatching Kafka event topic='{}', key='{}'", topic, key, ex);
        }
    }
}
