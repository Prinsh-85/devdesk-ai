package com.devdesk.rag.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configurable parameters for splitting extracted document text into overlapping chunks.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "rag.chunking")
public class ChunkingProperties {

    @Min(value = 1, message = "rag.chunking.chunk-size must be at least 1")
    private int chunkSize = 1000;

    @Min(value = 0, message = "rag.chunking.chunk-overlap must be 0 or greater")
    private int chunkOverlap = 200;

    @AssertTrue(message = "rag.chunking.chunk-overlap must be strictly less than rag.chunking.chunk-size")
    public boolean isOverlapValid() {
        return chunkOverlap < chunkSize;
    }
}
