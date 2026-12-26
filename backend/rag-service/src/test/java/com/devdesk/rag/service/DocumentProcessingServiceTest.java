package com.devdesk.rag.service;

import com.devdesk.rag.config.ChunkingProperties;
import com.devdesk.rag.dto.DocumentChunkResponse;
import com.devdesk.rag.dto.DocumentProcessingResponse;
import com.devdesk.rag.entity.DocumentChunk;
import com.devdesk.rag.exception.DocumentChunksNotFoundException;
import com.devdesk.rag.exception.EmptyDocumentException;
import com.devdesk.rag.exception.UnsupportedDocumentTypeException;
import com.devdesk.rag.exception.VectorStorageException;
import com.devdesk.rag.repository.DocumentChunkRepository;
import com.devdesk.rag.security.TenantContext;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentProcessingServiceTest {

    private static final String PDF_MIME = "application/pdf";
    private static final String DOCX_MIME =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private static final UUID TENANT_A = UUID.randomUUID();
    private static final TenantContext ADMIN_A = new TenantContext(
            UUID.randomUUID(), TENANT_A, "acme", "TENANT",
            Set.of("ADMIN"), Set.of("DOCUMENT_UPLOAD", "DOCUMENT_READ", "DOCUMENT_DELETE"), 1L);
    private static final TenantContext EMPLOYEE_A = new TenantContext(
            UUID.randomUUID(), TENANT_A, "acme", "TENANT",
            Set.of("EMPLOYEE"), Set.of("DOCUMENT_READ"), 1L);

    @Mock
    private DocumentChunkRepository documentChunkRepository;

    @Mock
    private VectorStoreService vectorStoreService;

    private ChunkingProperties chunkingProperties;
    private DocumentProcessingService processingService;

    @BeforeEach
    void setUp() {
        chunkingProperties = new ChunkingProperties();
        chunkingProperties.setChunkSize(100);
        chunkingProperties.setChunkOverlap(20);

        TextChunker textChunker = new TextChunker(chunkingProperties);
        processingService = new DocumentProcessingService(
                List.of(new PdfTextExtractor(), new DocxTextExtractor()),
                textChunker,
                documentChunkRepository,
                chunkingProperties,
                vectorStoreService
        );
    }

    @Test
    void processDocument_extractsChunksAndPersistsTenantMetadataForPdf() throws IOException {
        UUID docId = UUID.randomUUID();
        byte[] pdfBytes = createSamplePdf("DevDesk AI server access guide on page one.");
        MockMultipartFile file = new MockMultipartFile("file", "../../guides/access.pdf", PDF_MIME, pdfBytes);

        when(documentChunkRepository.saveAll(anyList())).thenAnswer(invocation -> {
            List<DocumentChunk> items = invocation.getArgument(0);
            for (DocumentChunk chunk : items) {
                chunk.setId(UUID.randomUUID());
            }
            return items;
        });

        DocumentProcessingResponse response = processingService.processDocument(
                file, docId, List.of("ADMIN", "SUPPORT_AGENT"), ADMIN_A);

        assertThat(response.documentId()).isEqualTo(docId);
        assertThat(response.originalFileName()).isEqualTo("access.pdf");
        assertThat(response.fileType()).isEqualTo("pdf");
        assertThat(response.totalPages()).isEqualTo(1);
        assertThat(response.totalChunks()).isEqualTo(1);
        assertThat(response.chunks().get(0).metadata())
                .containsEntry("tenantId", TENANT_A)
                .containsEntry("documentId", docId)
                .containsEntry("originalFileName", "access.pdf")
                .containsEntry("pageNumber", 1)
                .containsEntry("chunkIndex", 0);

        verify(documentChunkRepository).deleteByTenantIdAndDocumentId(TENANT_A, docId);
        verify(documentChunkRepository).saveAll(anyList());
        verify(vectorStoreService).indexChunks(eq(TENANT_A), eq(docId), anyList(), eq(Set.of("ADMIN", "SUPPORT_AGENT")));
    }

    @Test
    void processDocument_extractsChunksAndGeneratesDocumentIdForDocx() throws IOException {
        byte[] docxBytes = createSampleDocx("Employee onboarding checklist for engineering.");
        MockMultipartFile file = new MockMultipartFile("file", "onboarding.docx", DOCX_MIME, docxBytes);

        when(documentChunkRepository.saveAll(anyList())).thenAnswer(invocation -> {
            List<DocumentChunk> items = invocation.getArgument(0);
            for (DocumentChunk chunk : items) {
                chunk.setId(UUID.randomUUID());
            }
            return items;
        });

        DocumentProcessingResponse response = processingService.processDocument(file, null, null, ADMIN_A);

        assertThat(response.documentId()).isNotNull();
        assertThat(response.originalFileName()).isEqualTo("onboarding.docx");
        assertThat(response.fileType()).isEqualTo("docx");
        assertThat(response.totalChunks()).isEqualTo(1);
        assertThat(response.chunks().get(0).pageNumber()).isEqualTo(1);
    }

    @Test
    void processDocument_throwsEmptyDocumentException_whenFileIsEmpty() {
        MockMultipartFile empty = new MockMultipartFile("file", "empty.pdf", PDF_MIME, new byte[0]);

        assertThatThrownBy(() -> processingService.processDocument(empty, null, null, ADMIN_A))
                .isInstanceOf(EmptyDocumentException.class);

        verifyNoInteractions(documentChunkRepository);
    }

    @Test
    void processDocument_throwsUnsupportedDocumentTypeException_whenExtensionUnsupported() {
        MockMultipartFile txt = new MockMultipartFile(
                "file", "readme.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> processingService.processDocument(txt, null, null, ADMIN_A))
                .isInstanceOf(UnsupportedDocumentTypeException.class)
                .hasMessageContaining("Only PDF and DOCX");

        verifyNoInteractions(documentChunkRepository);
    }

    @Test
    void processDocument_throwsUnsupportedDocumentTypeException_whenMimeMismatchesExtension() {
        MockMultipartFile spoofed = new MockMultipartFile(
                "file", "fake.pdf", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> processingService.processDocument(spoofed, null, null, ADMIN_A))
                .isInstanceOf(UnsupportedDocumentTypeException.class)
                .hasMessageContaining("does not match");

        verifyNoInteractions(documentChunkRepository);
    }

    @Test
    void getChunksByDocumentId_returnsChunks_whenAuthorizedInTenant() {
        UUID docId = UUID.randomUUID();
        DocumentChunk chunk = DocumentChunk.builder()
                .id(UUID.randomUUID())
                .tenantId(TENANT_A)
                .documentId(docId)
                .allowedRoles("ADMIN,EMPLOYEE")
                .originalFileName("guide.pdf")
                .pageNumber(2)
                .chunkIndex(0)
                .content("Chunk text")
                .createdAt(Instant.now())
                .build();
        when(documentChunkRepository.findByTenantIdAndDocumentIdOrderByChunkIndexAsc(TENANT_A, docId))
                .thenReturn(List.of(chunk));

        List<DocumentChunkResponse> result = processingService.getChunksByDocumentId(docId, EMPLOYEE_A);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).pageNumber()).isEqualTo(2);
        assertThat(result.get(0).originalFileName()).isEqualTo("guide.pdf");
    }

    @Test
    void getChunksByDocumentId_throwsAccessDenied_whenEmployeeLacksRoleAccess() {
        UUID docId = UUID.randomUUID();
        DocumentChunk chunk = DocumentChunk.builder()
                .id(UUID.randomUUID())
                .tenantId(TENANT_A)
                .documentId(docId)
                .allowedRoles("ADMIN")
                .originalFileName("confidential.pdf")
                .pageNumber(1)
                .chunkIndex(0)
                .content("Secret")
                .createdAt(Instant.now())
                .build();
        when(documentChunkRepository.findByTenantIdAndDocumentIdOrderByChunkIndexAsc(TENANT_A, docId))
                .thenReturn(List.of(chunk));

        assertThatThrownBy(() -> processingService.getChunksByDocumentId(docId, EMPLOYEE_A))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void getChunksByDocumentId_throwsNotFound_whenMissingInTenant() {
        UUID docId = UUID.randomUUID();
        when(documentChunkRepository.findByTenantIdAndDocumentIdOrderByChunkIndexAsc(TENANT_A, docId))
                .thenReturn(List.of());

        assertThatThrownBy(() -> processingService.getChunksByDocumentId(docId, ADMIN_A))
                .isInstanceOf(DocumentChunksNotFoundException.class);
    }

    @Test
    void processDocument_propagatesVectorStorageException_whenEmbeddingFails() throws IOException {
        UUID docId = UUID.randomUUID();
        byte[] pdfBytes = createSamplePdf("DevDesk AI embedding failure propagation check.");
        MockMultipartFile file = new MockMultipartFile("file", "guide.pdf", PDF_MIME, pdfBytes);

        when(documentChunkRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new VectorStorageException("Embedding API error", new RuntimeException()))
                .when(vectorStoreService).indexChunks(eq(TENANT_A), eq(docId), anyList(), eq(Set.of("ADMIN", "EMPLOYEE", "SUPPORT_AGENT")));

        assertThatThrownBy(() -> processingService.processDocument(file, docId, null, ADMIN_A))
                .isInstanceOf(VectorStorageException.class);
    }

    @Test
    void deleteChunksByDocumentId_deletes_whenExistsInTenant() {
        UUID docId = UUID.randomUUID();
        when(documentChunkRepository.existsByTenantIdAndDocumentId(TENANT_A, docId)).thenReturn(true);

        processingService.deleteChunksByDocumentId(docId, ADMIN_A);

        verify(vectorStoreService).deleteDocumentVectors(TENANT_A, docId);
        verify(documentChunkRepository).deleteByTenantIdAndDocumentId(TENANT_A, docId);
    }

    private byte[] createSamplePdf(String text) throws IOException {
        try (PDDocument doc = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(50, 700);
                stream.showText(text);
                stream.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    private byte[] createSampleDocx(String text) throws IOException {
        try (XWPFDocument doc = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.createParagraph().createRun().setText(text);
            doc.write(out);
            return out.toByteArray();
        }
    }
}
