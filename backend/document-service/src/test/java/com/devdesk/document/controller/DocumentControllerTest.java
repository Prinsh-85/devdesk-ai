package com.devdesk.document.controller;

import com.devdesk.document.dto.DocumentDownload;
import com.devdesk.document.dto.DocumentResponse;
import com.devdesk.document.exception.DocumentNotFoundException;
import com.devdesk.document.exception.DocumentTooLargeException;
import com.devdesk.document.exception.GlobalExceptionHandler;
import com.devdesk.document.exception.InvalidDocumentException;
import com.devdesk.document.exception.StorageOperationException;
import com.devdesk.document.security.TenantContext;
import com.devdesk.document.service.DocumentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class DocumentControllerTest {

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private DocumentService documentService;

    private MockMvc mockMvc;
    private JwtAuthenticationToken authPrincipal;

    @BeforeEach
    void setUp() {
        DocumentController controller = new DocumentController(documentService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject(USER_ID.toString())
                .claim(TenantContext.CLAIM_TENANT_ID, TENANT_ID.toString())
                .claim(TenantContext.CLAIM_TENANT_SLUG, "acme")
                .claim(TenantContext.CLAIM_SCOPE_TYPE, "TENANT")
                .claim(TenantContext.CLAIM_ROLES, List.of("ADMIN"))
                .claim(TenantContext.CLAIM_PERMISSIONS, List.of("DOCUMENT_UPLOAD", "DOCUMENT_READ", "DOCUMENT_DELETE"))
                .claim(TenantContext.CLAIM_TOKEN_VERSION, 1L)
                .build();
        authPrincipal = new JwtAuthenticationToken(jwt, TenantContext.extractAuthorities(jwt));
    }

    @Test
    void uploadDocument_returnsCreated_whenValidPdfUploaded() throws Exception {
        UUID id = UUID.randomUUID();
        DocumentResponse response = new DocumentResponse(
                id, TENANT_ID, USER_ID, Set.of("ADMIN", "EMPLOYEE"),
                "architecture.pdf", id + ".pdf", "application/pdf", 120L,
                "tenants/" + TENANT_ID + "/documents/" + id + ".pdf", Instant.now()
        );
        when(documentService.uploadDocument(any(), any(), any(TenantContext.class))).thenReturn(response);

        MockMultipartFile file = new MockMultipartFile(
                "file", "architecture.pdf", "application/pdf", "pdf-data".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/documents/upload")
                        .file(file)
                        .param("allowedRoles", "ADMIN", "EMPLOYEE")
                        .principal(authPrincipal))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.tenantId").value(TENANT_ID.toString()))
                .andExpect(jsonPath("$.originalFileName").value("architecture.pdf"))
                .andExpect(jsonPath("$.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.fileSize").value(120));
    }

    @Test
    void uploadDocument_returnsCreated_whenValidDocxUploaded() throws Exception {
        UUID id = UUID.randomUUID();
        String docxMime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        DocumentResponse response = new DocumentResponse(
                id, TENANT_ID, USER_ID, Set.of("ADMIN", "EMPLOYEE", "SUPPORT_AGENT"),
                "policy.docx", id + ".docx", docxMime, 512L,
                "tenants/" + TENANT_ID + "/documents/" + id + ".docx", Instant.now()
        );
        when(documentService.uploadDocument(any(), any(), any(TenantContext.class))).thenReturn(response);

        MockMultipartFile file = new MockMultipartFile(
                "file", "policy.docx", docxMime, "docx-data".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/documents/upload").file(file).principal(authPrincipal))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.originalFileName").value("policy.docx"))
                .andExpect(jsonPath("$.contentType").value(docxMime));
    }

    @Test
    void uploadDocument_returnsBadRequest_whenFilePartIsMissing() throws Exception {
        mockMvc.perform(multipart("/api/documents/upload").principal(authPrincipal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void uploadDocument_returnsBadGateway_whenStorageFails() throws Exception {
        when(documentService.uploadDocument(any(), any(), any(TenantContext.class)))
                .thenThrow(new StorageOperationException("Failed to upload document to object storage", new RuntimeException()));

        MockMultipartFile file = new MockMultipartFile(
                "file", "guide.pdf", "application/pdf", "pdf-data".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/documents/upload").file(file).principal(authPrincipal))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    void uploadDocument_returnsBadRequest_whenValidationFails() throws Exception {
        when(documentService.uploadDocument(any(), any(), any(TenantContext.class)))
                .thenThrow(new InvalidDocumentException("Only PDF and DOCX files are allowed"));

        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "text".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/documents/upload").file(file).principal(authPrincipal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Only PDF and DOCX files are allowed"));
    }

    @Test
    void uploadDocument_returnsPayloadTooLarge_whenFileExceedsLimit() throws Exception {
        when(documentService.uploadDocument(any(), any(), any(TenantContext.class)))
                .thenThrow(new DocumentTooLargeException("File size exceeds maximum allowed limit"));

        MockMultipartFile file = new MockMultipartFile(
                "file", "huge.pdf", "application/pdf", "bytes".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/documents/upload").file(file).principal(authPrincipal))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.message").value("File size exceeds maximum allowed limit"));
    }

    @Test
    void listDocuments_returnsOkWithDocuments() throws Exception {
        UUID id = UUID.randomUUID();
        DocumentResponse doc = new DocumentResponse(
                id, TENANT_ID, USER_ID, Set.of("ADMIN", "EMPLOYEE"),
                "kb.docx", id + ".docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                256L, "tenants/" + TENANT_ID + "/documents/" + id + ".docx", Instant.now()
        );
        when(documentService.listDocuments(any(TenantContext.class))).thenReturn(List.of(doc));

        mockMvc.perform(get("/api/documents").principal(authPrincipal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()))
                .andExpect(jsonPath("$[0].originalFileName").value("kb.docx"));
    }

    @Test
    void listDocuments_returnsEmptyList_whenNoDocumentsExist() throws Exception {
        when(documentService.listDocuments(any(TenantContext.class))).thenReturn(List.of());

        mockMvc.perform(get("/api/documents").principal(authPrincipal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void downloadDocument_returnsFileStreamAndHeaders() throws Exception {
        UUID id = UUID.randomUUID();
        byte[] bytes = "sample-pdf-bytes".getBytes(StandardCharsets.UTF_8);
        DocumentDownload download = new DocumentDownload(
                "manual.pdf",
                "application/pdf",
                (long) bytes.length,
                new ByteArrayResource(bytes)
        );
        when(documentService.downloadDocument(eq(id), any(TenantContext.class))).thenReturn(download);

        mockMvc.perform(get("/api/documents/{id}/download", id).principal(authPrincipal))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("manual.pdf")))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, bytes.length))
                .andExpect(content().bytes(bytes));
    }

    @Test
    void downloadDocument_returnsNotFound_whenDocumentMissing() throws Exception {
        UUID id = UUID.randomUUID();
        when(documentService.downloadDocument(eq(id), any(TenantContext.class)))
                .thenThrow(new DocumentNotFoundException("Document not found with id: " + id));

        mockMvc.perform(get("/api/documents/{id}/download", id).principal(authPrincipal))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void downloadDocument_returnsBadGateway_whenStorageFails() throws Exception {
        UUID id = UUID.randomUUID();
        when(documentService.downloadDocument(eq(id), any(TenantContext.class)))
                .thenThrow(new StorageOperationException("Failed to download document from object storage", new RuntimeException()));

        mockMvc.perform(get("/api/documents/{id}/download", id).principal(authPrincipal))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    void downloadDocument_returnsBadRequest_whenIdIsInvalidUuid() throws Exception {
        mockMvc.perform(get("/api/documents/{id}/download", "not-a-uuid").principal(authPrincipal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void deleteDocument_returnsNoContent_whenDeleted() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/api/documents/{id}", id).principal(authPrincipal))
                .andExpect(status().isNoContent());

        verify(documentService).deleteDocument(eq(id), any(TenantContext.class));
    }

    @Test
    void deleteDocument_returnsNotFound_whenDocumentMissing() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new DocumentNotFoundException("Document not found with id: " + id))
                .when(documentService).deleteDocument(eq(id), any(TenantContext.class));

        mockMvc.perform(delete("/api/documents/{id}", id).principal(authPrincipal))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void deleteDocument_returnsBadRequest_whenIdIsInvalidUuid() throws Exception {
        mockMvc.perform(delete("/api/documents/{id}", "not-a-uuid").principal(authPrincipal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void deleteDocument_returnsBadGateway_whenStorageFails() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new StorageOperationException("Failed to delete document from object storage", new RuntimeException()))
                .when(documentService).deleteDocument(eq(id), any(TenantContext.class));

        mockMvc.perform(delete("/api/documents/{id}", id).principal(authPrincipal))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }
}
