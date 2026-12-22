package com.devdesk.rag.config;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Kafka topic names consumed by rag-service for asynchronous document ingestion and deletion.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "devdesk.kafka.topics")
public class RagKafkaProperties {

    @NotBlank(message = "devdesk.kafka.topics.document-uploaded must not be blank")
    private String documentUploaded = "devdesk.document.uploaded";

    @NotBlank(message = "devdesk.kafka.topics.document-deleted must not be blank")
    private String documentDeleted = "devdesk.document.deleted";
}
