package com.devdesk.document.service;

import com.devdesk.document.config.S3Properties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * Verifies connectivity and bucket availability against S3-compatible object storage (SILO/MinIO).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StorageHealthCheck implements ApplicationRunner {

    private final S3Client s3Client;
    private final S3Properties s3Properties;

    @Override
    public void run(ApplicationArguments args) {
        boolean healthy = checkBucketConnectivity();
        if (!healthy) {
            log.warn("S3 storage connectivity check did not pass at startup for bucket '{}'",
                    s3Properties.getBucket());
        }
    }

    /**
     * Issues a {@link HeadBucketRequest} to verify that the configured S3 endpoint is reachable
     * and the target bucket exists and is accessible.
     *
     * @return {@code true} if the bucket is reachable; {@code false} otherwise
     */
    public boolean checkBucketConnectivity() {
        String bucket = s3Properties.getBucket();
        String endpoint = s3Properties.getEndpoint();

        if (!StringUtils.hasText(bucket)) {
            log.error("S3 bucket connectivity check skipped: storage.s3.bucket is blank or not configured");
            return false;
        }

        log.info("Checking S3 bucket connectivity for bucket='{}' at endpoint='{}'", bucket, endpoint);

        try {
            HeadBucketRequest request = HeadBucketRequest.builder()
                    .bucket(bucket)
                    .build();

            HeadBucketResponse response = s3Client.headBucket(request);
            int statusCode = (response != null && response.sdkHttpResponse() != null)
                    ? response.sdkHttpResponse().statusCode()
                    : 200;

            log.info("S3 bucket connectivity check succeeded: bucket='{}', endpoint='{}', status={}",
                    bucket, endpoint, statusCode);
            return true;
        } catch (NoSuchBucketException e) {
            log.error("S3 bucket '{}' does not exist at endpoint '{}' (status={})",
                    bucket, endpoint, e.statusCode(), e);
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                log.error("S3 bucket '{}' was not found at endpoint '{}' (status=404)",
                        bucket, endpoint, e);
            } else {
                String errorCode = e.awsErrorDetails() != null ? e.awsErrorDetails().errorCode() : "N/A";
                log.error("S3 service error during connectivity check for bucket='{}' at endpoint='{}' (status={}, errorCode={}, requestId={}): {}",
                        bucket, endpoint, e.statusCode(), errorCode, e.requestId(), e.getMessage(), e);
            }
            return false;
        } catch (SdkClientException e) {
            log.error("Failed to reach S3 storage at endpoint='{}' for bucket='{}': {}",
                    endpoint, bucket, e.getMessage(), e);
            return false;
        } catch (Exception e) {
            log.error("Unexpected error during S3 connectivity check for bucket='{}' at endpoint='{}': {}",
                    bucket, endpoint, e.getMessage(), e);
            return false;
        }
    }
    
}
