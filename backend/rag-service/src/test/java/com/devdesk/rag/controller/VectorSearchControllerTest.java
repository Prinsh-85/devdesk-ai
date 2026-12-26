package com.devdesk.rag.controller;

import com.devdesk.rag.dto.SimilarChunkResponse;
import com.devdesk.rag.exception.GlobalExceptionHandler;
import com.devdesk.rag.exception.InvalidSearchQueryException;
import com.devdesk.rag.exception.VectorStorageException;
import com.devdesk.rag.security.TenantContext;
import com.devdesk.rag.service.VectorStoreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class VectorSearchControllerTest {

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private VectorStoreService vectorStoreService;

    private MockMvc mockMvc;
    private JwtAuthenticationToken authPrincipal;

    @BeforeEach
    void setUp() {
        VectorSearchController controller = new VectorSearchController(vectorStoreService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject(USER_ID.toString())
                .claim(TenantContext.CLAIM_TENANT_ID, TENANT_ID.toString())
                .claim(TenantContext.CLAIM_ROLES, List.of("ADMIN"))
                .claim(TenantContext.CLAIM_PERMISSIONS, List.of("RAG_SEARCH", "DOCUMENT_DELETE"))
                .claim(TenantContext.CLAIM_TOKEN_VERSION, 1L)
                .build();
        authPrincipal = new JwtAuthenticationToken(jwt, TenantContext.extractAuthorities(jwt));
    }

    @Test
    void searchGet_returnsMatchingChunks() throws Exception {
        UUID docId = UUID.randomUUID();
        SimilarChunkResponse match = new SimilarChunkResponse(
                "vec-1", docId, "access.pdf", 2, 1,
                "Request staging access via DevOps portal.", 0.89,
                Map.of("documentId", docId.toString(), "pageNumber", 2)
        );
        when(vectorStoreService.similaritySearch(any(TenantContext.class), eq("staging access"), eq(3), eq(docId)))
                .thenReturn(List.of(match));

        mockMvc.perform(get("/api/rag/vectors/search")
                        .param("query", "staging access")
                        .param("topK", "3")
                        .param("documentId", docId.toString())
                        .principal(authPrincipal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].documentId").value(docId.toString()))
                .andExpect(jsonPath("$[0].originalFileName").value("access.pdf"))
                .andExpect(jsonPath("$[0].pageNumber").value(2))
                .andExpect(jsonPath("$[0].score").value(0.89));
    }

    @Test
    void searchPost_returnsMatchingChunks() throws Exception {
        UUID docId = UUID.randomUUID();
        SimilarChunkResponse match = new SimilarChunkResponse(
                "vec-2", docId, "guide.docx", 1, 0, "Guide text", 0.94, Map.of());
        when(vectorStoreService.similaritySearch(any(TenantContext.class), eq("onboarding"), eq(5), isNull()))
                .thenReturn(List.of(match));

        String payload = """
                {
                  "query": "onboarding",
                  "topK": 5
                }
                """;

        mockMvc.perform(post("/api/rag/vectors/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .principal(authPrincipal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].originalFileName").value("guide.docx"));
    }

    @Test
    void searchPost_returnsBadRequest_whenQueryIsBlank() throws Exception {
        String payload = """
                {
                  "query": "   ",
                  "topK": 5
                }
                """;

        mockMvc.perform(post("/api/rag/vectors/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .principal(authPrincipal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void searchGet_returnsBadRequest_whenTopKInvalid() throws Exception {
        when(vectorStoreService.similaritySearch(any(TenantContext.class), eq("query"), eq(0), isNull()))
                .thenThrow(new InvalidSearchQueryException("topK (0) must be between 1 and 50"));

        mockMvc.perform(get("/api/rag/vectors/search")
                        .param("query", "query")
                        .param("topK", "0")
                        .principal(authPrincipal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void searchGet_returnsBadGateway_whenVectorStoreFails() throws Exception {
        when(vectorStoreService.similaritySearch(any(TenantContext.class), eq("query"), isNull(), isNull()))
                .thenThrow(new VectorStorageException("Failed to execute vector similarity search", new RuntimeException()));

        mockMvc.perform(get("/api/rag/vectors/search").param("query", "query").principal(authPrincipal))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    void deleteVectors_returnsNoContent() throws Exception {
        UUID docId = UUID.randomUUID();

        mockMvc.perform(delete("/api/rag/vectors/{documentId}", docId).principal(authPrincipal))
                .andExpect(status().isNoContent());

        verify(vectorStoreService).deleteDocumentVectors(TENANT_ID, docId);
    }

    @Test
    void deleteVectors_returnsBadGateway_whenDeleteFails() throws Exception {
        UUID docId = UUID.randomUUID();
        doThrow(new VectorStorageException("Delete failed", new RuntimeException()))
                .when(vectorStoreService).deleteDocumentVectors(TENANT_ID, docId);

        mockMvc.perform(delete("/api/rag/vectors/{documentId}", docId).principal(authPrincipal))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }
}
