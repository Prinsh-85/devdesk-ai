package com.devdesk.rag;

import com.devdesk.rag.repository.ChatMessageRepository;
import com.devdesk.rag.repository.ChatSessionRepository;
import com.devdesk.rag.repository.DocumentChunkRepository;
import com.devdesk.rag.service.RagChatService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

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
class RagServiceApplicationTests {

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

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private ChatModel wiredChatModel;

    @Autowired
    private EmbeddingModel wiredEmbeddingModel;

    @Autowired
    private VectorStore wiredVectorStore;

    @Autowired
    private RagChatService ragChatService;

    @Test
    void contextLoads() {
        assertThat(wiredChatModel).isNotNull();
        assertThat(wiredEmbeddingModel).isNotNull();
        assertThat(wiredVectorStore).isNotNull();
        assertThat(ragChatService).isNotNull();
    }
}
