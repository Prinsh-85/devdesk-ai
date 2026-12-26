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
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Live integration test calling the real Google Gemini EmbeddingModel (768 dimensions)
 * and persisting/searching/deleting in PostgreSQL + pgvector.
 * Requires RUN_PGVECTOR_IT=true, DB_PASSWORD, and GEMINI_API_KEY.
 */
@Tag("live-integration")
@EnabledIfEnvironmentVariable(named = "RUN_PGVECTOR_IT", matches = "true")
@EnabledIfEnvironmentVariable(named = "GEMINI_API_KEY", matches = ".+")
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "spring.ai.openai.api-key=integration-test-groq-key"
})
class LiveGeminiPgVectorIntegrationTest {

    static {
        // PostgreSQL 17 rejects Windows Java's legacy Asia/Calcutta alias in the JDBC startup packet.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
    }

    @Autowired
    private DocumentProcessingService processingService;

    @Autowired
    private VectorStoreService vectorStoreService;

    @Autowired
    private EmbeddingModel embeddingModel;

    @Autowired
    private DocumentChunkRepository chunkRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ChatModel chatModel;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void generateRealGeminiEmbeddingsAndQueryPgVector() throws IOException {
        assertThat(embeddingModel.embed("DevDesk AI embedding dimension probe")).hasSize(768);

        UUID tenantId = UUID.randomUUID();
        TenantContext context = new TenantContext(
                UUID.randomUUID(), tenantId, "acme", "TENANT",
                Set.of("ADMIN"), Set.of("DOCUMENT_UPLOAD", "RAG_SEARCH", "DOCUMENT_DELETE"), 1L);
        UUID docId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "devops-runbook.pdf",
                "application/pdf",
                createSamplePdf("To request staging cluster access, submit a DevOps ticket with your employee ID.")
        );

        try {
            DocumentProcessingResponse processed = processingService.processDocument(file, docId, null, context);
            assertThat(processed.totalChunks()).isGreaterThanOrEqualTo(1);

            List<SimilarChunkResponse> results = vectorStoreService.similaritySearch(
                    context, "How do I get staging cluster access?", 3, docId);
            assertThat(results).isNotEmpty();
            assertThat(results.get(0).documentId()).isEqualTo(docId);
            assertThat(results.get(0).originalFileName()).isEqualTo("devops-runbook.pdf");
            assertThat(results.get(0).pageNumber()).isEqualTo(1);

            processingService.deleteChunksByDocumentId(docId, context);
            Integer remaining = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM rag_schema.vector_store WHERE metadata->>'documentId' = ?",
                    Integer.class,
                    docId.toString()
            );
            assertThat(remaining).isZero();
        } finally {
            jdbcTemplate.update("DELETE FROM rag_schema.vector_store WHERE metadata->>'documentId' = ?", docId.toString());
            jdbcTemplate.update("DELETE FROM rag_schema.document_chunks WHERE document_id = ?", docId);
        }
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
