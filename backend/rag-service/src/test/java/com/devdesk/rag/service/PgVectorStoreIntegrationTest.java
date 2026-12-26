package com.devdesk.rag.service;

import com.devdesk.rag.dto.DocumentProcessingResponse;
import com.devdesk.rag.dto.SimilarChunkResponse;
import com.devdesk.rag.repository.DocumentChunkRepository;
import com.devdesk.rag.security.TenantContext;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.BatchingStrategy;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingOptions;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Integration test verifying real PostgreSQL 17 + pgvector storage, deduplication,
 * tenant isolation, role-restricted vector search, topK filtering, and deletion against devdesk_db.rag_schema.
 * Run with RUN_PGVECTOR_IT=true and DB_PASSWORD set against a running pgvector PostgreSQL instance.
 */
@Tag("integration")
@EnabledIfEnvironmentVariable(named = "RUN_PGVECTOR_IT", matches = "true")
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "spring.ai.openai.api-key=integration-test-groq-key",
        "spring.ai.google.genai.embedding.api-key=integration-test-gemini-key"
})
class PgVectorStoreIntegrationTest {

    static {
        // PostgreSQL 17 rejects Windows Java's legacy Asia/Calcutta alias in the JDBC startup packet.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
    }

    private static final int DIMENSIONS = 768;

    @Autowired
    private DocumentProcessingService processingService;

    @Autowired
    private VectorStoreService vectorStoreService;

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private DocumentChunkRepository chunkRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ChatModel chatModel;

    @MockitoBean
    private EmbeddingModel embeddingModel;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void processSearchIsolateByTenantAndRoleDeduplicateAndDeleteAgainstPgVector() throws IOException {
        assertThat(vectorStore).isInstanceOf(PgVectorStore.class);

        when(embeddingModel.dimensions()).thenReturn(DIMENSIONS);
        when(embeddingModel.embed(anyString())).thenAnswer(inv -> deterministicVector(inv.getArgument(0)));
        when(embeddingModel.embed(any(Document.class))).thenAnswer(inv -> {
            Document doc = inv.getArgument(0);
            return deterministicVector(doc.getText());
        });
        when(embeddingModel.embed(anyList())).thenAnswer(inv -> {
            List<String> texts = inv.getArgument(0);
            return texts.stream().map(this::deterministicVector).toList();
        });
        when(embeddingModel.embed(anyList(), any(EmbeddingOptions.class), any(BatchingStrategy.class)))
                .thenAnswer(inv -> {
                    List<Document> docs = inv.getArgument(0);
                    return docs.stream().map(doc -> deterministicVector(doc.getText())).toList();
                });
        when(embeddingModel.call(any(EmbeddingRequest.class))).thenAnswer(inv -> {
            EmbeddingRequest req = inv.getArgument(0);
            List<Embedding> embeddings = new ArrayList<>();
            for (int i = 0; i < req.getInstructions().size(); i++) {
                embeddings.add(new Embedding(deterministicVector(req.getInstructions().get(i)), i));
            }
            return new EmbeddingResponse(embeddings);
        });

        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        TenantContext adminA = new TenantContext(
                UUID.randomUUID(), tenantA, "acme", "TENANT",
                Set.of("ADMIN"), Set.of("DOCUMENT_UPLOAD", "RAG_SEARCH", "DOCUMENT_DELETE"), 1L);
        TenantContext employeeA = new TenantContext(
                UUID.randomUUID(), tenantA, "acme", "TENANT",
                Set.of("EMPLOYEE"), Set.of("RAG_SEARCH"), 1L);
        TenantContext adminB = new TenantContext(
                UUID.randomUUID(), tenantB, "beta", "TENANT",
                Set.of("ADMIN"), Set.of("DOCUMENT_UPLOAD", "RAG_SEARCH", "DOCUMENT_DELETE"), 1L);

        UUID docA = UUID.randomUUID();
        UUID docARestricted = UUID.randomUUID();
        UUID docB = UUID.randomUUID();
        MockMultipartFile fileA = new MockMultipartFile(
                "file",
                "access.pdf",
                "application/pdf",
                createSamplePdf("DevDesk AI staging server access requires DevOps approval.")
        );
        MockMultipartFile fileARestricted = new MockMultipartFile(
                "file",
                "payroll-audit.pdf",
                "application/pdf",
                createSamplePdf("Confidential executive payroll budget and bonus schedule.")
        );
        MockMultipartFile fileB = new MockMultipartFile(
                "file",
                "leave.pdf",
                "application/pdf",
                createSamplePdf("Annual leave policy allows twenty paid vacation days per year.")
        );

        try {
            DocumentProcessingResponse firstRunA = processingService.processDocument(
                    fileA, docA, List.of("ADMIN", "EMPLOYEE"), adminA);
            processingService.processDocument(
                    fileARestricted, docARestricted, List.of("ADMIN"), adminA);
            DocumentProcessingResponse runB = processingService.processDocument(
                    fileB, docB, List.of("ADMIN", "EMPLOYEE"), adminB);
            assertThat(firstRunA.totalChunks()).isGreaterThanOrEqualTo(1);
            assertThat(runB.totalChunks()).isGreaterThanOrEqualTo(1);

            // Re-process docA and verify no duplicate vector rows are created
            processingService.processDocument(fileA, docA, List.of("ADMIN", "EMPLOYEE"), adminA);
            Integer vectorCountA = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM rag_schema.vector_store WHERE metadata->>'documentId' = ?",
                    Integer.class,
                    docA.toString()
            );
            assertThat(vectorCountA).isEqualTo(firstRunA.totalChunks());

            // Verify EMPLOYEE in Tenant A sees docA but NEVER sees ADMIN-only docARestricted or Tenant B's docB
            List<SimilarChunkResponse> employeeMatches = vectorStoreService.similaritySearch(
                    employeeA, "Confidential executive payroll budget", 10, null);
            assertThat(employeeMatches)
                    .extracting(SimilarChunkResponse::documentId)
                    .contains(docA)
                    .doesNotContain(docARestricted, docB);

            // Verify ADMIN in Tenant A sees docARestricted and NEVER sees Tenant B's docB
            List<SimilarChunkResponse> adminAMatches = vectorStoreService.similaritySearch(
                    adminA, "Confidential executive payroll budget", 10, null);
            assertThat(adminAMatches)
                    .extracting(SimilarChunkResponse::documentId)
                    .contains(docARestricted)
                    .doesNotContain(docB);

            // Verify ADMIN in Tenant B only sees docB even when requesting topK=10
            List<SimilarChunkResponse> adminBMatches = vectorStoreService.similaritySearch(
                    adminB, "staging server access", 10, null);
            assertThat(adminBMatches)
                    .extracting(SimilarChunkResponse::documentId)
                    .containsExactly(docB);

            // Deleting docA removes docA's vectors and chunks while leaving docB intact
            processingService.deleteChunksByDocumentId(docA, adminA);
            Integer afterDeleteA = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM rag_schema.vector_store WHERE metadata->>'documentId' = ?",
                    Integer.class,
                    docA.toString()
            );
            Integer intactB = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM rag_schema.vector_store WHERE metadata->>'documentId' = ?",
                    Integer.class,
                    docB.toString()
            );
            assertThat(afterDeleteA).isZero();
            assertThat(intactB).isEqualTo(runB.totalChunks());
            assertThat(chunkRepository.existsByTenantIdAndDocumentId(tenantA, docA)).isFalse();
            assertThat(chunkRepository.existsByTenantIdAndDocumentId(tenantB, docB)).isTrue();
        } finally {
            jdbcTemplate.update("DELETE FROM rag_schema.vector_store WHERE metadata->>'documentId' IN (?, ?, ?)",
                    docA.toString(), docARestricted.toString(), docB.toString());
            jdbcTemplate.update("DELETE FROM rag_schema.document_chunks WHERE document_id IN (?, ?, ?)",
                    docA, docARestricted, docB);
        }
    }

    private float[] deterministicVector(String text) {
        float[] vector = new float[DIMENSIONS];
        int hash = (text == null) ? 1 : text.hashCode();
        vector[0] = 1.0f;
        vector[1] = (hash & 0xFF) / 255.0f;
        vector[2] = ((hash >> 8) & 0xFF) / 255.0f;
        return vector;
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
}
