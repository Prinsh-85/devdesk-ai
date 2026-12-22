package com.devdesk.rag.service;

import com.devdesk.rag.config.S3Properties;
import com.devdesk.rag.exception.DocumentExtractionException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * Downloads raw document bytes from SILO (S3-compatible object storage) for Kafka-triggered ingestion.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentStorageClient {

    private final S3Client s3Client;
    private final S3Properties s3Properties;

    /**
     * Fetches an object's bytes from SILO using the event's bucket (or configured default bucket).
     */
    public byte[] downloadObject(String bucket, String storageKey) {
        if (!StringUtils.hasText(storageKey)) {
            throw new IllegalArgumentException("storageKey must not be blank");
        }
        String resolvedBucket = StringUtils.hasText(bucket) ? bucket : s3Properties.getBucket();

        try {
            GetObjectRequest request = GetObjectRequest.builder()
                    .bucket(resolvedBucket)
                    .key(storageKey)
                    .build();

            ResponseBytes<GetObjectResponse> responseBytes = s3Client.getObjectAsBytes(request);
            byte[] content = responseBytes.asByteArray();
            log.debug("Downloaded {} bytes from S3 bucket='{}', key='{}'", content.length, resolvedBucket, storageKey);
            return content;
        } catch (S3Exception | SdkClientException ex) {
            log.error("Failed to download document from S3 bucket='{}', key='{}'", resolvedBucket, storageKey, ex);
            throw new DocumentExtractionException(
                    "Failed to download document from object storage for key: " + storageKey, ex);
        }
    }
}
