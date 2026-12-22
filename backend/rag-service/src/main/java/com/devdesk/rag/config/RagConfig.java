package com.devdesk.rag.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers RAG configuration properties.
 */
@Configuration
@EnableConfigurationProperties({
        ChunkingProperties.class,
        VectorSearchProperties.class,
        RagChatProperties.class,
        RagKafkaProperties.class
})
public class RagConfig {
}
