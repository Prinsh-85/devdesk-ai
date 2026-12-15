package com.devdesk.document.config;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties for S3-compatible object storage (SILO/MinIO).
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "storage.s3")
public class S3Properties {

    @NotBlank(message = "storage.s3.endpoint must not be blank")
    private String endpoint;

    @NotBlank(message = "storage.s3.bucket must not be blank")
    private String bucket;

    @NotBlank(message = "storage.s3.region must not be blank")
    private String region;

    @NotBlank(message = "storage.s3.access-key must not be blank")
    private String accessKey;

    @NotBlank(message = "storage.s3.secret-key must not be blank")
    private String secretKey;

    @Override
    public String toString() {
        return "S3Properties{endpoint='%s', bucket='%s', region='%s'}".formatted(endpoint, bucket, region);
    }
}
