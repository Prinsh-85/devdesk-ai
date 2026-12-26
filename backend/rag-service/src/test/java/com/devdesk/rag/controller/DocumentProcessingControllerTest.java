package com.devdesk.rag.controller;

import com.devdesk.rag.dto.DocumentChunkResponse;
import com.devdesk.rag.dto.DocumentProcessingResponse;
import com.devdesk.rag.exception.DocumentChunksNotFoundException;
import com.devdesk.rag.exception.DocumentExtractionException;
import com.devdesk.rag.exception.EmptyDocumentException;
import com.devdesk.rag.exception.GlobalExceptionHandler;
import com.devdesk.rag.exception.UnsupportedDocumentTypeException;
import com.devdesk.rag.security.TenantContext;
import com.devdesk.rag.service.DocumentProcessingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class DocumentProcessingControllerTest {

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private DocumentProcessingService processingService;

    private MockMvc mockMvc;
    private JwtAuthenticationToken authPrincipal;

    @BeforeEach
    void setUp() {
        DocumentProcessingController controller = new DocumentProcessingController(processingService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject(USER_ID.toString())
                .claim(TenantContext.CLAIM_TENANT_ID, TENANT_ID.toString())
                .claim(TenantContext.CLAIM_ROLES, List.of("ADMIN"))
                .claim(TenantContext.CLAIM_PERMISSIONS, List.of("DOCUMENT_UPLOAD", "DOCUMENT_READ", "DOCUMENT_DELETE"))
                .claim(TenantContext.CLAIM_TOKEN_VERSION, 1L)
                .build();
        authPrincipal = new JwtAuthenticationToken(jwt, TenantContext.extractAuthorities(jwt));
    }

    @Test
    void processDocument_returnsCreated_whenValidDocumentProcessed() throws Exception {
        UUID docId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();
        DocumentChunkResponse chunk = new DocumentChunkResponse(
                chunkId, docId, "manual.pdf", 1, 0, "Extracted text",
                Map.of("tenantId", TENANT_ID, "documentId", docId, "originalFileName", "manual.pdf",
                        "pageNumber", 1, "chunkIndex", 0),
                Instant.now()
        );
        DocumentProcessingResponse response = new DocumentProcessingResponse(
                docId, "manual.pdf", "pdf", 1, 1, 1000, 200, List.of(chunk)
        );
        when(processingService.processDocument(any(), eq(docId), any(), any(TenantContext.class)))
                .thenReturn(response);

        MockMultipartFile file = new MockMultipartFile(
                "file", "manual.pdf", "application/pdf", "pdf-bytes".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/rag/documents/process")
                        .file(file)
                        .param("documentId", docId.toString())
                        .principal(authPrincipal))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.documentId").value(docId.toString()))
                .andExpect(jsonPath("$.originalFileName").value("manual.pdf"))
                .andExpect(jsonPath("$.totalChunks").value(1))
                .andExpect(jsonPath("$.chunks[0].metadata.pageNumber").value(1));
    }

    @Test
    void processDocument_returnsBadRequest_whenDocumentIsEmpty() throws Exception {
        when(processingService.processDocument(any(), any(), any(), any(TenantContext.class)))
                .thenThrow(new EmptyDocumentException("Uploaded document must not be empty"));

        MockMultipartFile file = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);

        mockMvc.perform(multipart("/api/rag/documents/process").file(file).principal(authPrincipal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void processDocument_returnsUnsupportedMediaType_whenFileTypeUnsupported() throws Exception {
        when(processingService.processDocument(any(), any(), any(), any(TenantContext.class)))
                .thenThrow(new UnsupportedDocumentTypeException("Only PDF and DOCX files are supported"));

        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "text".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/rag/documents/process").file(file).principal(authPrincipal))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
    }

    @Test
    void processDocument_returnsUnprocessableEntity_whenExtractionFails() throws Exception {
        when(processingService.processDocument(any(), any(), any(), any(TenantContext.class)))
                .thenThrow(new DocumentExtractionException("Failed to extract text from PDF", new RuntimeException()));

        MockMultipartFile file = new MockMultipartFile(
                "file", "corrupt.pdf", "application/pdf", "bad".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/rag/documents/process").file(file).principal(authPrincipal))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void getDocumentChunks_returnsOk_whenChunksExist() throws Exception {
        UUID docId = UUID.randomUUID();
        DocumentChunkResponse chunk = new DocumentChunkResponse(
                UUID.randomUUID(), docId, "manual.pdf", 1, 0, "Chunk content",
                Map.of("tenantId", TENANT_ID, "documentId", docId, "originalFileName", "manual.pdf",
                        "pageNumber", 1, "chunkIndex", 0),
                Instant.now()
        );
        when(processingService.getChunksByDocumentId(eq(docId), any(TenantContext.class))).thenReturn(List.of(chunk));

        mockMvc.perform(get("/api/rag/documents/{documentId}/chunks", docId).principal(authPrincipal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].documentId").value(docId.toString()))
                .andExpect(jsonPath("$[0].pageNumber").value(1));
    }

    @Test
    void getDocumentChunks_returnsNotFound_whenMissing() throws Exception {
        UUID docId = UUID.randomUUID();
        when(processingService.getChunksByDocumentId(eq(docId), any(TenantContext.class)))
                .thenThrow(new DocumentChunksNotFoundException("No processed chunks found"));

        mockMvc.perform(get("/api/rag/documents/{documentId}/chunks", docId).principal(authPrincipal))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void deleteDocumentChunks_returnsNoContent_whenDeleted() throws Exception {
        UUID docId = UUID.randomUUID();

        mockMvc.perform(delete("/api/rag/documents/{documentId}/chunks", docId).principal(authPrincipal))
                .andExpect(status().isNoContent());

        verify(processingService).deleteChunksByDocumentId(eq(docId), any(TenantContext.class));
    }
}
