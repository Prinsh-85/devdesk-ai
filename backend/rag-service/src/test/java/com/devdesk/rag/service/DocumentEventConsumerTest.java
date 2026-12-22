package com.devdesk.rag.service;

import com.devdesk.rag.dto.DocumentProcessingResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentEventConsumerTest {

    @Mock
    private DocumentStorageClient documentStorageClient;

    @Mock
    private DocumentProcessingService documentProcessingService;

    private DocumentEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new DocumentEventConsumer(documentStorageClient, documentProcessingService);
    }

    @Test
    void onDocumentUploaded_downloadsFromSiloAndProcessesDocument() {
        UUID docId = UUID.randomUUID();
        byte[] pdfBytes = "%PDF-1.7 sample".getBytes(StandardCharsets.UTF_8);
        String payload = """
                {
                  "documentId": "%s",
                  "originalFileName": "runbook.pdf",
                  "storedFileName": "%s.pdf",
                  "contentType": "application/pdf",
                  "fileSize": 15,
                  "bucket": "devdesk-documents",
                  "storageKey": "documents/%s.pdf",
                  "uploadedAt": "2026-12-22T10:00:00Z"
                }
                """.formatted(docId, docId, docId);

        when(documentStorageClient.downloadObject("devdesk-documents", "documents/" + docId + ".pdf"))
                .thenReturn(pdfBytes);
        when(documentProcessingService.processDocument(docId, "runbook.pdf", "application/pdf", pdfBytes))
                .thenReturn(new DocumentProcessingResponse(docId, "runbook.pdf", "pdf", 1, 1, 1000, 200, List.of()));

        consumer.onDocumentUploaded(payload);

        verify(documentStorageClient).downloadObject("devdesk-documents", "documents/" + docId + ".pdf");
        verify(documentProcessingService).processDocument(docId, "runbook.pdf", "application/pdf", pdfBytes);
    }

    @Test
    void onDocumentUploaded_ignoresMalformedPayload() {
        consumer.onDocumentUploaded("not-json");
        consumer.onDocumentUploaded("{\"originalFileName\":\"missing-id.pdf\"}");

        verifyNoInteractions(documentStorageClient, documentProcessingService);
    }

    @Test
    void onDocumentDeleted_triggersIdempotentCleanup() {
        UUID docId = UUID.randomUUID();
        String payload = """
                {
                  "documentId": "%s",
                  "storageKey": "documents/%s.pdf",
                  "deletedAt": "2026-12-22T10:05:00Z"
                }
                """.formatted(docId, docId);

        consumer.onDocumentDeleted(payload);

        verify(documentProcessingService).deleteDocumentDataIfPresent(docId);
    }
}
