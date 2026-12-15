package com.devdesk.document.service;

import com.devdesk.document.config.S3Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.http.SdkHttpResponse;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StorageHealthCheckTest {

    private static final String TEST_ENDPOINT = "http://localhost:9000";
    private static final String TEST_BUCKET = "devdesk-documents";

    @Mock
    private S3Client s3Client;

    @Mock
    private S3Properties s3Properties;

    @InjectMocks
    private StorageHealthCheck storageHealthCheck;

    @BeforeEach
    void setUp() {
        when(s3Properties.getBucket()).thenReturn(TEST_BUCKET);
        when(s3Properties.getEndpoint()).thenReturn(TEST_ENDPOINT);
    }

    @Test
    void checkBucketConnectivity_returnsTrue_whenHeadBucketSucceeds() {
        HeadBucketResponse response = (HeadBucketResponse) HeadBucketResponse.builder()
                .sdkHttpResponse(SdkHttpResponse.builder().statusCode(200).build())
                .build();
        when(s3Client.headBucket(any(HeadBucketRequest.class))).thenReturn(response);

        boolean healthy = storageHealthCheck.checkBucketConnectivity();

        assertThat(healthy).isTrue();
        ArgumentCaptor<HeadBucketRequest> captor = ArgumentCaptor.forClass(HeadBucketRequest.class);
        verify(s3Client).headBucket(captor.capture());
        assertThat(captor.getValue().bucket()).isEqualTo(TEST_BUCKET);
    }

    @Test
    void checkBucketConnectivity_returnsFalse_whenNoSuchBucketExceptionThrown() {
        when(s3Client.headBucket(any(HeadBucketRequest.class)))
                .thenThrow(NoSuchBucketException.builder().statusCode(404).message("Bucket not found").build());

        boolean healthy = storageHealthCheck.checkBucketConnectivity();

        assertThat(healthy).isFalse();
        verify(s3Client).headBucket(any(HeadBucketRequest.class));
    }

    @Test
    void checkBucketConnectivity_returnsFalse_whenS3ExceptionWith403Thrown() {
        S3Exception forbidden = (S3Exception) S3Exception.builder()
                .statusCode(403)
                .requestId("req-123")
                .awsErrorDetails(AwsErrorDetails.builder()
                        .errorCode("AccessDenied")
                        .errorMessage("Access Denied")
                        .build())
                .message("Access Denied")
                .build();
        when(s3Client.headBucket(any(HeadBucketRequest.class))).thenThrow(forbidden);

        boolean healthy = storageHealthCheck.checkBucketConnectivity();

        assertThat(healthy).isFalse();
        verify(s3Client).headBucket(any(HeadBucketRequest.class));
    }

    @Test
    void checkBucketConnectivity_returnsFalse_whenS3ExceptionWith404Thrown() {
        when(s3Client.headBucket(any(HeadBucketRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(404).message("Not Found").build());

        boolean healthy = storageHealthCheck.checkBucketConnectivity();

        assertThat(healthy).isFalse();
        verify(s3Client).headBucket(any(HeadBucketRequest.class));
    }

    @Test
    void checkBucketConnectivity_returnsFalse_whenSdkClientExceptionThrown() {
        when(s3Client.headBucket(any(HeadBucketRequest.class)))
                .thenThrow(SdkClientException.create("Unable to execute HTTP request: Connection refused"));

        boolean healthy = storageHealthCheck.checkBucketConnectivity();

        assertThat(healthy).isFalse();
        verify(s3Client).headBucket(any(HeadBucketRequest.class));
    }

    @Test
    void checkBucketConnectivity_returnsFalse_whenUnexpectedExceptionThrown() {
        when(s3Client.headBucket(any(HeadBucketRequest.class)))
                .thenThrow(new IllegalStateException("Unexpected client failure"));

        boolean healthy = storageHealthCheck.checkBucketConnectivity();

        assertThat(healthy).isFalse();
        verify(s3Client).headBucket(any(HeadBucketRequest.class));
    }

    @Test
    void checkBucketConnectivity_returnsFalseAndSkipsClient_whenBucketIsBlank() {
        when(s3Properties.getBucket()).thenReturn("  ");

        boolean healthy = storageHealthCheck.checkBucketConnectivity();

        assertThat(healthy).isFalse();
        verifyNoInteractions(s3Client);
    }

    @Test
    void run_executesHeadBucketCheckAtStartup() {
        HeadBucketResponse response = (HeadBucketResponse) HeadBucketResponse.builder()
                .sdkHttpResponse(SdkHttpResponse.builder().statusCode(200).build())
                .build();
        when(s3Client.headBucket(any(HeadBucketRequest.class))).thenReturn(response);

        storageHealthCheck.run(new DefaultApplicationArguments());

        verify(s3Client).headBucket(any(HeadBucketRequest.class));
    }
}
