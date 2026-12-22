package com.devdesk.rag.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configurable parameters for pgvector similarity search.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "rag.search")
public class VectorSearchProperties {

    @Min(value = 1, message = "rag.search.default-top-k must be at least 1")
    private int defaultTopK = 5;

    @Min(value = 1, message = "rag.search.max-top-k must be at least 1")
    private int maxTopK = 50;

    @DecimalMin(value = "0.0", message = "rag.search.similarity-threshold must be >= 0.0")
    @DecimalMax(value = "1.0", message = "rag.search.similarity-threshold must be <= 1.0")
    private double similarityThreshold = 0.0;

    @AssertTrue(message = "rag.search.default-top-k must be less than or equal to rag.search.max-top-k")
    public boolean isTopKRangeValid() {
        return defaultTopK <= maxTopK;
    }
}
