package com.devdesk.document.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

import java.net.URI;

/**
 * Configures the AWS SDK v2 S3Client for SILO (MinIO-compatible) object storage.
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(S3Properties.class)
public class S3Config {

    @Bean
    public S3Client s3Client(S3Properties properties) {
        URI endpointUri = parseEndpointUri(properties.getEndpoint());
        AwsBasicCredentials credentials = AwsBasicCredentials.create(
                properties.getAccessKey(),
                properties.getSecretKey()
        );

        log.info("Configuring S3Client for endpoint='{}', region='{}', bucket='{}', pathStyleAccess=true",
                endpointUri, properties.getRegion(), properties.getBucket());

        return S3Client.builder()
                .endpointOverride(endpointUri)
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(credentials))
                .serviceConfiguration(
                        S3Configuration.builder()
                                .pathStyleAccessEnabled(true)
                                .build()
                )
                .build();
    }

    private URI parseEndpointUri(String endpoint) {
        URI uri = URI.create(endpoint.trim());
        if (!StringUtils.hasText(uri.getScheme()) || !StringUtils.hasText(uri.getHost())) {
            throw new IllegalArgumentException(
                    "Invalid storage.s3.endpoint '%s': must include scheme and host (e.g. http://localhost:9000)"
                            .formatted(endpoint)
            );
        }
        return uri;
    }
}
