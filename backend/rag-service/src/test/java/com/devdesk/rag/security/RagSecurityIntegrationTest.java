package com.devdesk.rag.security;

import com.devdesk.rag.entity.ChatSession;
import com.devdesk.rag.entity.DocumentChunk;
import com.devdesk.rag.repository.ChatMessageRepository;
import com.devdesk.rag.repository.ChatSessionRepository;
import com.devdesk.rag.repository.DocumentChunkRepository;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "spring.ai.openai.api-key=test-groq-key",
        "spring.ai.google.genai.embedding.api-key=test-gemini-key",
        "storage.s3.endpoint=http://localhost:9000",
        "storage.s3.bucket=devdesk-documents",
        "storage.s3.region=us-east-1",
        "storage.s3.access-key=test-access-key",
        "storage.s3.secret-key=test-secret-key"
})
class RagSecurityIntegrationTest {

    @TestConfiguration
    static class Rs256TestConfig {

        @Bean
        KeyPair testRsaKeyPair() throws Exception {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        }

        @Bean
        @Primary
        JwtDecoder testRagJwtDecoder(KeyPair testRsaKeyPair) {
            NimbusJwtDecoder decoder = NimbusJwtDecoder
                    .withPublicKey((RSAPublicKey) testRsaKeyPair.getPublic())
                    .build();
            decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("devdesk-ai-auth"));
            return decoder;
        }
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private KeyPair testRsaKeyPair;

    @MockitoBean
    private DocumentChunkRepository documentChunkRepository;

    @MockitoBean
    private ChatSessionRepository chatSessionRepository;

    @MockitoBean
    private ChatMessageRepository chatMessageRepository;

    @MockitoBean
    private ChatModel chatModel;

    @MockitoBean
    private EmbeddingModel embeddingModel;

    @MockitoBean
    private VectorStore vectorStore;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void rejectsUnauthenticatedRequestsWith401() throws Exception {
        mockMvc.perform(get("/api/rag/chat/sessions"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/rag/vectors/search").param("query", "onboarding"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void enforcesTenantAndRoleIsolationOnVectorSearchChunksAndChatSessions() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        UUID employeeAId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        UUID sessionAId = UUID.randomUUID();

        String employeeAToken = signToken(
                employeeAId, tenantA, "acme",
                List.of("EMPLOYEE"), List.of("DOCUMENT_READ", "RAG_SEARCH", "RAG_CHAT"));
        String adminBToken = signToken(
                UUID.randomUUID(), tenantB, "beta",
                List.of("ADMIN"), List.of("DOCUMENT_READ", "RAG_SEARCH", "RAG_CHAT"));
        String noChatPermsToken = signToken(
                UUID.randomUUID(), tenantA, "acme",
                List.of("VIEWER"), List.of("DOCUMENT_READ"));

        // Missing RAG_CHAT authority returns 403 even if client tries to spoof headers
        mockMvc.perform(post("/api/rag/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"How does onboarding work?\"}")
                        .header("Authorization", "Bearer " + noChatPermsToken)
                        .header("X-Permissions", "RAG_CHAT,RAG_SEARCH")
                        .header("X-Roles", "ADMIN"))
                .andExpect(status().isForbidden());

        // ADMIN-only document chunks return 403 for EMPLOYEE in Tenant A and 404 for Tenant B
        DocumentChunk adminChunk = DocumentChunk.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantA)
                .documentId(docId)
                .allowedRoles("ADMIN")
                .originalFileName("exec-plan.pdf")
                .pageNumber(1)
                .chunkIndex(0)
                .content("Confidential board notes")
                .createdAt(Instant.now())
                .build();
        when(documentChunkRepository.findByTenantIdAndDocumentIdOrderByChunkIndexAsc(tenantA, docId))
                .thenReturn(List.of(adminChunk));
        when(documentChunkRepository.findByTenantIdAndDocumentIdOrderByChunkIndexAsc(tenantB, docId))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/rag/documents/{documentId}/chunks", docId)
                        .header("Authorization", "Bearer " + employeeAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/rag/documents/{documentId}/chunks", docId)
                        .header("Authorization", "Bearer " + adminBToken)
                        .header("X-Tenant-Id", tenantA.toString()))
                .andExpect(status().isNotFound());

        // Chat session owned by employeeA in Tenant A cannot be read by Tenant B
        ChatSession sessionA = ChatSession.builder()
                .id(sessionAId)
                .tenantId(tenantA)
                .userId(employeeAId)
                .title("Onboarding")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        when(chatSessionRepository.findByIdAndTenantIdAndUserId(sessionAId, tenantA, employeeAId))
                .thenReturn(Optional.of(sessionA));
        when(chatSessionRepository.findByIdAndTenantIdAndUserId(sessionAId, tenantB, employeeAId))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/rag/chat/sessions/{sessionId}", sessionAId)
                        .header("Authorization", "Bearer " + adminBToken)
                        .header("X-Tenant-Id", tenantA.toString()))
                .andExpect(status().isNotFound());

        // Vector search filters out unauthorized/cross-tenant chunks even if mock store returns them
        Document publicDocA = Document.builder()
                .id("v-public")
                .text("Onboarding guide")
                .metadata(Map.of(
                        "tenantId", tenantA.toString(),
                        "allowedRoles", List.of("ADMIN", "EMPLOYEE"),
                        "documentId", docId.toString(),
                        "originalFileName", "onboarding.pdf",
                        "pageNumber", 1,
                        "chunkIndex", 0
                ))
                .score(0.9)
                .build();
        Document secretDocA = Document.builder()
                .id("v-secret")
                .text("Admin secret")
                .metadata(Map.of(
                        "tenantId", tenantA.toString(),
                        "allowedRoles", List.of("ADMIN"),
                        "documentId", UUID.randomUUID().toString(),
                        "originalFileName", "secret.pdf",
                        "pageNumber", 1,
                        "chunkIndex", 0
                ))
                .score(0.95)
                .build();
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(publicDocA, secretDocA));

        mockMvc.perform(get("/api/rag/vectors/search")
                        .param("query", "onboarding")
                        .header("Authorization", "Bearer " + employeeAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].originalFileName").value("onboarding.pdf"));
    }

    private String signToken(
            UUID userId, UUID tenantId, String tenantSlug, List<String> roles, List<String> permissions) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("devdesk-ai-auth")
                .subject(userId.toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .claim(TenantContext.CLAIM_TENANT_ID, tenantId.toString())
                .claim(TenantContext.CLAIM_TENANT_SLUG, tenantSlug)
                .claim(TenantContext.CLAIM_SCOPE_TYPE, "TENANT")
                .claim(TenantContext.CLAIM_ROLES, roles)
                .claim(TenantContext.CLAIM_PERMISSIONS, permissions)
                .claim(TenantContext.CLAIM_TOKEN_VERSION, 1L)
                .build();

        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) testRsaKeyPair.getPrivate()));
        return jwt.serialize();
    }
}
