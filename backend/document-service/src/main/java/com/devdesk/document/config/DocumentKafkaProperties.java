package com.devdesk.document.config;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Kafka topic names for document lifecycle events published by document-service.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "devdesk.kafka.topics")
public class DocumentKafkaProperties {

    @NotBlank(message = "devdesk.kafka.topics.document-uploaded must not be blank")
    private String documentUploaded = "devdesk.document.uploaded";

    @NotBlank(message = "devdesk.kafka.topics.document-deleted must not be blank")
    private String documentDeleted = "devdesk.document.deleted";
}
