package com.devdesk.document.config;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties governing document upload validation limits.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "document.upload")
public class DocumentUploadProperties {

    @NotNull(message = "document.upload.max-file-size must not be null")
    private DataSize maxFileSize = DataSize.ofMegabytes(10);
}
