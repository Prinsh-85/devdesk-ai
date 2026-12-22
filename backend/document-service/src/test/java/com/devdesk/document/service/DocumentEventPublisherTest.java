package com.devdesk.document.service;

import com.devdesk.document.config.DocumentKafkaProperties;
import com.devdesk.document.entity.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentEventPublisherTest {

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private DocumentKafkaProperties properties;
    private DocumentEventPublisher publisher;

    @BeforeEach
    void setUp() {
        properties = new DocumentKafkaProperties();
        publisher = new DocumentEventPublisher(kafkaTemplate, properties);
    }

    @Test
    void publishDocumentUploaded_sendsJsonEventKeyedByDocumentId() {
        UUID docId = UUID.randomUUID();
        Document doc = Document.builder()
                .id(docId)
                .originalFileName("policy.pdf")
                .storedFileName(docId + ".pdf")
                .contentType("application/pdf")
                .fileSize(1024L)
                .storageKey("documents/" + docId + ".pdf")
                .uploadedAt(Instant.parse("2026-12-22T10:00:00Z"))
                .build();

        when(kafkaTemplate.send(eq("devdesk.document.uploaded"), eq(docId.toString()), anyString()))
                .thenReturn(new CompletableFuture<>());

        publisher.publishDocumentUploaded(doc, "devdesk-documents");

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq("devdesk.document.uploaded"), eq(docId.toString()), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue())
                .contains(docId.toString())
                .contains("\"originalFileName\":\"policy.pdf\"")
                .contains("\"bucket\":\"devdesk-documents\"")
                .contains("\"storageKey\":\"documents/" + docId + ".pdf\"");
    }

    @Test
    void publishDocumentDeleted_sendsJsonEventKeyedByDocumentId() {
        UUID docId = UUID.randomUUID();
        Document doc = Document.builder()
                .id(docId)
                .storageKey("documents/" + docId + ".pdf")
                .build();

        when(kafkaTemplate.send(eq("devdesk.document.deleted"), eq(docId.toString()), anyString()))
                .thenReturn(new CompletableFuture<>());

        publisher.publishDocumentDeleted(doc);

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq("devdesk.document.deleted"), eq(docId.toString()), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue())
                .contains(docId.toString())
                .contains("\"storageKey\":\"documents/" + docId + ".pdf\"");
    }

    @Test
    void publishDocumentUploaded_doesNotThrow_whenKafkaTemplateThrows() {
        UUID docId = UUID.randomUUID();
        Document doc = Document.builder()
                .id(docId)
                .originalFileName("policy.pdf")
                .storedFileName(docId + ".pdf")
                .contentType("application/pdf")
                .fileSize(128L)
                .storageKey("documents/" + docId + ".pdf")
                .uploadedAt(Instant.now())
                .build();

        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("Broker unavailable"));

        assertThatCode(() -> publisher.publishDocumentUploaded(doc, "devdesk-documents"))
                .doesNotThrowAnyException();
    }
}
