package com.devdesk.rag.service;

import com.devdesk.rag.config.S3Properties;
import com.devdesk.rag.exception.DocumentExtractionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentStorageClientTest {

    @Mock
    private S3Client s3Client;

    @Mock
    private S3Properties s3Properties;

    private DocumentStorageClient client;

    @BeforeEach
    void setUp() {
        lenient().when(s3Properties.getBucket()).thenReturn("devdesk-documents");
        client = new DocumentStorageClient(s3Client, s3Properties);
    }

    @Test
    void downloadObject_returnsBytesUsingEventBucketOrDefault() {
        byte[] expected = "%PDF-1.7 sample".getBytes(StandardCharsets.UTF_8);
        ResponseBytes<GetObjectResponse> responseBytes =
                ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), expected);
        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class))).thenReturn(responseBytes);

        byte[] actual = client.downloadObject(null, "documents/test.pdf");

        assertThat(actual).isEqualTo(expected);
        ArgumentCaptor<GetObjectRequest> captor = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(s3Client).getObjectAsBytes(captor.capture());
        assertThat(captor.getValue().bucket()).isEqualTo("devdesk-documents");
        assertThat(captor.getValue().key()).isEqualTo("documents/test.pdf");
    }

    @Test
    void downloadObject_throwsDocumentExtractionException_whenS3Fails() {
        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(404).message("NoSuchKey").build());

        assertThatThrownBy(() -> client.downloadObject("devdesk-documents", "documents/missing.pdf"))
                .isInstanceOf(DocumentExtractionException.class)
                .hasMessageContaining("missing.pdf");
    }

    @Test
    void downloadObject_throwsDocumentExtractionException_whenSdkClientFails() {
        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenThrow(SdkClientException.create("Connection refused"));

        assertThatThrownBy(() -> client.downloadObject("devdesk-documents", "documents/a.pdf"))
                .isInstanceOf(DocumentExtractionException.class);
    }
}
