package com.devdesk.rag.service;

import com.devdesk.rag.dto.DocumentProcessingResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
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
    void onDocumentUploaded_downloadsFromSiloAndProcessesTenantDocument() {
        UUID tenantId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String storageKey = "tenants/" + tenantId + "/documents/" + docId + ".pdf";
        byte[] pdfBytes = "%PDF-1.7 sample".getBytes(StandardCharsets.UTF_8);
        String payload = """
                {
                  "documentId": "%s",
                  "tenantId": "%s",
                  "uploadedBy": "%s",
                  "allowedRoles": ["ADMIN", "SUPPORT_AGENT"],
                  "originalFileName": "runbook.pdf",
                  "storedFileName": "%s.pdf",
                  "contentType": "application/pdf",
                  "fileSize": 15,
                  "bucket": "devdesk-documents",
                  "storageKey": "%s",
                  "uploadedAt": "2026-12-22T10:00:00Z"
                }
                """.formatted(docId, tenantId, userId, docId, storageKey);

        when(documentStorageClient.downloadObject("devdesk-documents", storageKey))
                .thenReturn(pdfBytes);
        when(documentProcessingService.processDocument(
                tenantId, docId, "runbook.pdf", "application/pdf", pdfBytes, Set.of("ADMIN", "SUPPORT_AGENT")))
                .thenReturn(new DocumentProcessingResponse(docId, "runbook.pdf", "pdf", 1, 1, 1000, 200, List.of()));

        consumer.onDocumentUploaded(payload);

        verify(documentStorageClient).downloadObject("devdesk-documents", storageKey);
        verify(documentProcessingService).processDocument(
                tenantId, docId, "runbook.pdf", "application/pdf", pdfBytes, Set.of("ADMIN", "SUPPORT_AGENT"));
    }

    @Test
    void onDocumentUploaded_ignoresMalformedOrMismatchedTenantPrefixPayload() {
        UUID tenantId = UUID.randomUUID();
        UUID otherTenantId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();

        consumer.onDocumentUploaded("not-json");
        consumer.onDocumentUploaded("{\"originalFileName\":\"missing-id.pdf\"}");
        consumer.onDocumentUploaded("""
                {
                  "documentId": "%s",
                  "tenantId": "%s",
                  "storageKey": "tenants/%s/documents/%s.pdf"
                }
                """.formatted(docId, tenantId, otherTenantId, docId));

        verifyNoInteractions(documentStorageClient, documentProcessingService);
    }

    @Test
    void onDocumentDeleted_triggersTenantScopedIdempotentCleanup() {
        UUID tenantId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        String payload = """
                {
                  "documentId": "%s",
                  "tenantId": "%s",
                  "storageKey": "tenants/%s/documents/%s.pdf",
                  "deletedAt": "2026-12-22T10:05:00Z"
                }
                """.formatted(docId, tenantId, tenantId, docId);

        consumer.onDocumentDeleted(payload);

        verify(documentProcessingService).deleteDocumentDataIfPresent(tenantId, docId);
    }
}
