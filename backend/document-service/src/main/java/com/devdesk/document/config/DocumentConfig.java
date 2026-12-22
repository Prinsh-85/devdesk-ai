package com.devdesk.document.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers document upload configuration properties.
 */
@Configuration
@EnableConfigurationProperties({DocumentUploadProperties.class, DocumentKafkaProperties.class})
public class DocumentConfig {
}
