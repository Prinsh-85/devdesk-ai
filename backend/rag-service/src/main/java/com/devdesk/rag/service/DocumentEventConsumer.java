package com.devdesk.rag.service;

import com.devdesk.rag.dto.DocumentProcessingResponse;
import com.devdesk.rag.event.DocumentDeletedEvent;
import com.devdesk.rag.event.DocumentUploadedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumes document lifecycle events from Apache Kafka and triggers asynchronous
 * SILO download, text extraction, chunking, embedding generation, or vector deletion.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentEventConsumer {

    private static final JsonMapper JSON_MAPPER = JsonMapper.shared();

    private final DocumentStorageClient documentStorageClient;
    private final DocumentProcessingService documentProcessingService;

    @KafkaListener(
            topics = "${devdesk.kafka.topics.document-uploaded:devdesk.document.uploaded}",
            groupId = "${spring.kafka.consumer.group-id:rag-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onDocumentUploaded(String payload) {
        DocumentUploadedEvent event = parseEvent(payload, DocumentUploadedEvent.class, "document-uploaded");
        if (event == null
                || event.documentId() == null
                || event.tenantId() == null
                || !StringUtils.hasText(event.storageKey())) {
            log.warn("Ignoring invalid or tenant-less document-uploaded event payload='{}'", payload);
            return;
        }
        String expectedPrefix = "tenants/" + event.tenantId() + "/";
        if (!event.storageKey().startsWith(expectedPrefix)) {
            log.warn("Rejecting document-uploaded event with mismatched tenant storage prefix: tenantId='{}', key='{}'",
                    event.tenantId(), event.storageKey());
            return;
        }

        log.info("Consumed document-uploaded event tenantId='{}', documentId='{}', file='{}', key='{}'",
                event.tenantId(), event.documentId(), event.originalFileName(), event.storageKey());

        byte[] content = documentStorageClient.downloadObject(event.bucket(), event.storageKey());
        DocumentProcessingResponse response = documentProcessingService.processDocument(
                event.tenantId(),
                event.documentId(),
                event.originalFileName(),
                event.contentType(),
                content,
                event.allowedRoles()
        );

        log.info("Indexed Kafka-uploaded tenantId='{}', documentId='{}', chunks={}",
                event.tenantId(), event.documentId(), response.totalChunks());
    }

    @KafkaListener(
            topics = "${devdesk.kafka.topics.document-deleted:devdesk.document.deleted}",
            groupId = "${spring.kafka.consumer.group-id:rag-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onDocumentDeleted(String payload) {
        DocumentDeletedEvent event = parseEvent(payload, DocumentDeletedEvent.class, "document-deleted");
        if (event == null || event.documentId() == null || event.tenantId() == null) {
            log.warn("Ignoring invalid or tenant-less document-deleted event payload='{}'", payload);
            return;
        }

        log.info("Consumed document-deleted event tenantId='{}', documentId='{}'",
                event.tenantId(), event.documentId());
        documentProcessingService.deleteDocumentDataIfPresent(event.tenantId(), event.documentId());
    }

    private <T> T parseEvent(String payload, Class<T> eventType, String topicLabel) {
        if (!StringUtils.hasText(payload)) {
            return null;
        }
        try {
            return JSON_MAPPER.readValue(payload, eventType);
        } catch (JacksonException ex) {
            log.error("Failed to deserialize Kafka {} payload; skipping malformed message", topicLabel, ex);
            return null;
        }
    }
}
