package com.devdesk.rag.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configurable parameters for grounded RAG question answering and conversation memory.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "rag.chat")
public class RagChatProperties {

    @Min(value = 0, message = "rag.chat.max-history-messages must be at least 0")
    @Max(value = 50, message = "rag.chat.max-history-messages must not exceed 50")
    private int maxHistoryMessages = 10;

    @Min(value = 100, message = "rag.chat.citation-excerpt-length must be at least 100")
    @Max(value = 2000, message = "rag.chat.citation-excerpt-length must not exceed 2000")
    private int citationExcerptLength = 300;

    @NotBlank(message = "rag.chat.no-context-response must not be blank")
    private String noContextResponse =
            "I could not find relevant information in the uploaded company documents to answer this question.";

    @NotBlank(message = "rag.chat.default-model must not be blank")
    private String defaultModel = "openai/gpt-oss-120b";
}
