package com.devdesk.rag;

import com.devdesk.rag.repository.DocumentChunkRepository;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "eureka.client.enabled=false",
        "spring.ai.openai.api-key=test-groq-key",
        "spring.ai.google.genai.embedding.api-key=test-gemini-key"
})
class RagServiceApplicationTests {

    @MockitoBean
    private DocumentChunkRepository documentChunkRepository;

    @MockitoBean
    private ChatModel chatModel;

    @MockitoBean
    private EmbeddingModel embeddingModel;

    @MockitoBean
    private VectorStore vectorStore;

    @Autowired
    private ChatModel wiredChatModel;

    @Autowired
    private EmbeddingModel wiredEmbeddingModel;

    @Autowired
    private VectorStore wiredVectorStore;

    @Test
    void contextLoads() {
        assertThat(wiredChatModel).isNotNull();
        assertThat(wiredEmbeddingModel).isNotNull();
        assertThat(wiredVectorStore).isNotNull();
    }
}
