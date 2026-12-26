package com.devdesk.rag.service;

import com.devdesk.rag.dto.ChatAnswerResponse;
import com.devdesk.rag.dto.ChatMessageResponse;
import com.devdesk.rag.dto.ChatRequest;
import com.devdesk.rag.dto.ChatSessionDetailResponse;
import com.devdesk.rag.dto.DocumentProcessingResponse;
import com.devdesk.rag.entity.ChatRole;
import com.devdesk.rag.security.TenantContext;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end live integration test exercising PDF extraction, Gemini embeddings,
 * PostgreSQL pgvector similarity search, Groq ChatModel answer generation, citations,
 * persisted chat history, and feedback.
 * Requires RUN_PGVECTOR_IT=true, DB_PASSWORD, GEMINI_API_KEY, and GROQ_API_KEY.
 */
@Tag("live-integration")
@EnabledIfEnvironmentVariable(named = "RUN_PGVECTOR_IT", matches = "true")
@EnabledIfEnvironmentVariable(named = "GEMINI_API_KEY", matches = ".+")
@EnabledIfEnvironmentVariable(named = "GROQ_API_KEY", matches = ".+")
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=false"
})
class LiveRagChatIntegrationTest {

    static {
        // PostgreSQL 17 rejects Windows Java's legacy Asia/Calcutta alias in the JDBC startup packet.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
    }

    @Autowired
    private DocumentProcessingService processingService;

    @Autowired
    private RagChatService ragChatService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void endToEndRagChatWithRealGeminiPgVectorAndGroq() throws IOException {
        UUID tenantId = UUID.randomUUID();
        TenantContext context = new TenantContext(
                UUID.randomUUID(), tenantId, "acme", "TENANT",
                Set.of("ADMIN"), Set.of("DOCUMENT_UPLOAD", "RAG_CHAT", "RAG_SEARCH", "DOCUMENT_DELETE"), 1L);
        UUID docId = UUID.randomUUID();
        UUID sessionId = null;

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "staging-access-policy.pdf",
                "application/pdf",
                createSamplePdf("To request DevDesk staging server access, open the DevOps Portal, "
                        + "enter your employee ID, select Staging Environment, and wait for DevOps approval.")
        );

        try {
            DocumentProcessingResponse processed = processingService.processDocument(file, docId, null, context);
            assertThat(processed.totalChunks()).isGreaterThanOrEqualTo(1);

            ChatAnswerResponse answer = ragChatService.ask(
                    new ChatRequest("How do I request staging server access?", null, 3, docId), context);
            sessionId = answer.sessionId();

            assertThat(sessionId).isNotNull();
            assertThat(answer.grounded()).isTrue();
            assertThat(answer.answer()).isNotBlank();
            assertThat(answer.answer().toLowerCase()).containsAnyOf("devops", "employee", "portal", "staging");
            assertThat(answer.citations()).isNotEmpty();
            assertThat(answer.citations().get(0).documentId()).isEqualTo(docId);
            assertThat(answer.citations().get(0).originalFileName()).isEqualTo("staging-access-policy.pdf");
            assertThat(answer.citations().get(0).pageNumber()).isEqualTo(1);

            ChatSessionDetailResponse session = ragChatService.getSession(sessionId, context);
            assertThat(session.messages()).hasSize(2);
            assertThat(session.messages().get(0).role()).isEqualTo(ChatRole.USER);
            assertThat(session.messages().get(1).role()).isEqualTo(ChatRole.ASSISTANT);
            assertThat(session.messages().get(1).citations()).isNotEmpty();

            ChatMessageResponse rated = ragChatService.submitFeedback(answer.messageId(), 1, context);
            assertThat(rated.feedback()).isEqualTo(1);

            ragChatService.deleteSession(sessionId, context);
            sessionId = null;
            processingService.deleteChunksByDocumentId(docId, context);
        } finally {
            if (sessionId != null) {
                jdbcTemplate.update(
                        "DELETE FROM rag_schema.chat_message_citations WHERE message_id IN "
                                + "(SELECT id FROM rag_schema.chat_messages WHERE session_id = ?)",
                        sessionId);
                jdbcTemplate.update("DELETE FROM rag_schema.chat_messages WHERE session_id = ?", sessionId);
                jdbcTemplate.update("DELETE FROM rag_schema.chat_sessions WHERE id = ?", sessionId);
            }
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
