package com.devdesk.document.service;

import com.devdesk.document.config.DocumentUploadProperties;
import com.devdesk.document.config.S3Properties;
import com.devdesk.document.dto.DocumentDownload;
import com.devdesk.document.dto.DocumentResponse;
import com.devdesk.document.entity.Document;
import com.devdesk.document.exception.DocumentNotFoundException;
import com.devdesk.document.exception.DocumentTooLargeException;
import com.devdesk.document.exception.InvalidDocumentException;
import com.devdesk.document.exception.StorageOperationException;
import com.devdesk.document.repository.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    private static final String TEST_BUCKET = "devdesk-documents";
    private static final String PDF_MIME = "application/pdf";
    private static final String DOCX_MIME =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private S3Client s3Client;

    @Mock
    private S3Properties s3Properties;

    @Mock
    private DocumentUploadProperties uploadProperties;

    @Mock
    private DocumentEventPublisher documentEventPublisher;

    @InjectMocks
    private DocumentService documentService;

    @BeforeEach
    void setUp() {
        lenient().when(s3Properties.getBucket()).thenReturn(TEST_BUCKET);
        lenient().when(uploadProperties.getMaxFileSize()).thenReturn(DataSize.ofMegabytes(10));
    }

    @Test
    void uploadDocument_uploadsPdfToS3AndPersistsMetadata() {
        byte[] content = "%PDF-1.7 sample content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "guide.pdf", PDF_MIME, content);
        UUID generatedId = UUID.randomUUID();

        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());
        when(documentRepository.save(any(Document.class))).thenAnswer(invocation -> {
            Document doc = invocation.getArgument(0);
            doc.setId(generatedId);
            return doc;
        });

        DocumentResponse response = documentService.uploadDocument(file);

        assertThat(response.id()).isEqualTo(generatedId);
        assertThat(response.originalFileName()).isEqualTo("guide.pdf");
        assertThat(response.storedFileName()).endsWith(".pdf");
        assertThat(response.contentType()).isEqualTo(PDF_MIME);
        assertThat(response.fileSize()).isEqualTo(content.length);
        assertThat(response.storageKey()).isEqualTo("documents/" + response.storedFileName());
        assertThat(response.uploadedAt()).isNotNull();

        ArgumentCaptor<PutObjectRequest> putCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(putCaptor.capture(), any(RequestBody.class));
        assertThat(putCaptor.getValue().bucket()).isEqualTo(TEST_BUCKET);
        assertThat(putCaptor.getValue().key()).isEqualTo(response.storageKey());
        assertThat(putCaptor.getValue().contentType()).isEqualTo(PDF_MIME);
        assertThat(putCaptor.getValue().contentLength()).isEqualTo(content.length);
        verify(documentEventPublisher).publishDocumentUploaded(any(Document.class), any(String.class));
    }

    @Test
    void uploadDocument_uploadsDocxToS3AndPersistsMetadata() {
        byte[] content = new byte[]{0x50, 0x4B, 0x03, 0x04, 0x14};
        MockMultipartFile file = new MockMultipartFile("file", "policy.DOCX", DOCX_MIME, content);

        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());
        when(documentRepository.save(any(Document.class))).thenAnswer(invocation -> {
            Document doc = invocation.getArgument(0);
            doc.setId(UUID.randomUUID());
            return doc;
        });

        DocumentResponse response = documentService.uploadDocument(file);

        assertThat(response.originalFileName()).isEqualTo("policy.DOCX");
        assertThat(response.storedFileName()).endsWith(".docx");
        assertThat(response.contentType()).isEqualTo(DOCX_MIME);
    }

    @Test
    void uploadDocument_sanitizesPathTraversalInFilename() {
        byte[] content = "%PDF-1.4".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "../../etc/runbook.pdf", PDF_MIME, content);

        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());
        when(documentRepository.save(any(Document.class))).thenAnswer(invocation -> {
            Document doc = invocation.getArgument(0);
            doc.setId(UUID.randomUUID());
            return doc;
        });

        DocumentResponse response = documentService.uploadDocument(file);

        assertThat(response.originalFileName()).isEqualTo("runbook.pdf");
    }

    @Test
    void uploadDocument_throwsInvalidDocumentException_whenFilenameContainsNullByte() {
        byte[] content = "%PDF-1.4".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "report\0.pdf", PDF_MIME, content);

        assertThatThrownBy(() -> documentService.uploadDocument(file))
                .isInstanceOf(InvalidDocumentException.class)
                .hasMessageContaining("valid filename");

        verifyNoInteractions(s3Client, documentRepository);
    }

    @Test
    void uploadDocument_throwsInvalidDocumentException_whenFileIsEmpty() {
        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.pdf", PDF_MIME, new byte[0]);

        assertThatThrownBy(() -> documentService.uploadDocument(emptyFile))
                .isInstanceOf(InvalidDocumentException.class)
                .hasMessageContaining("empty");

        verifyNoInteractions(s3Client, documentRepository);
    }

    @Test
    void uploadDocument_throwsInvalidDocumentException_whenExtensionIsNotAllowed() {
        MockMultipartFile textFile = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> documentService.uploadDocument(textFile))
                .isInstanceOf(InvalidDocumentException.class)
                .hasMessageContaining("Only PDF and DOCX");

        verifyNoInteractions(s3Client, documentRepository);
    }

    @Test
    void uploadDocument_throwsInvalidDocumentException_whenContentTypeMismatchesExtension() {
        MockMultipartFile spoofed = new MockMultipartFile(
                "file", "script.pdf", "text/plain", "not a pdf".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> documentService.uploadDocument(spoofed))
                .isInstanceOf(InvalidDocumentException.class)
                .hasMessageContaining("does not match");

        verifyNoInteractions(s3Client, documentRepository);
    }

    @Test
    void uploadDocument_throwsDocumentTooLargeException_whenFileExceedsMaxSize() {
        when(uploadProperties.getMaxFileSize()).thenReturn(DataSize.ofBytes(5));
        MockMultipartFile largeFile = new MockMultipartFile(
                "file", "big.pdf", PDF_MIME, "1234567890".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> documentService.uploadDocument(largeFile))
                .isInstanceOf(DocumentTooLargeException.class)
                .hasMessageContaining("exceeds maximum allowed limit");

        verifyNoInteractions(s3Client, documentRepository);
    }

    @Test
    void uploadDocument_throwsStorageOperationException_whenS3PutFails() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "guide.pdf", PDF_MIME, "pdf-bytes".getBytes(StandardCharsets.UTF_8));
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(S3Exception.builder().statusCode(500).message("S3 failure").build());

        assertThatThrownBy(() -> documentService.uploadDocument(file))
                .isInstanceOf(StorageOperationException.class)
                .hasMessageContaining("Failed to upload");

        verify(documentRepository, never()).save(any());
    }

    @Test
    void uploadDocument_throwsStorageOperationException_whenS3ClientUnreachableOnUpload() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "guide.pdf", PDF_MIME, "pdf-bytes".getBytes(StandardCharsets.UTF_8));
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(SdkClientException.create("Connection refused"));

        assertThatThrownBy(() -> documentService.uploadDocument(file))
                .isInstanceOf(StorageOperationException.class)
                .hasMessageContaining("Failed to upload");

        verify(documentRepository, never()).save(any());
    }

    @Test
    void uploadDocument_rollsBackS3Object_whenDatabaseSaveFails() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "guide.pdf", PDF_MIME, "pdf-bytes".getBytes(StandardCharsets.UTF_8));
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());
        when(documentRepository.save(any(Document.class)))
                .thenThrow(new IllegalStateException("DB connection error"));

        assertThatThrownBy(() -> documentService.uploadDocument(file))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB connection error");

        ArgumentCaptor<DeleteObjectRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(deleteCaptor.capture());
        assertThat(deleteCaptor.getValue().bucket()).isEqualTo(TEST_BUCKET);
        assertThat(deleteCaptor.getValue().key()).startsWith("documents/");
    }

    @Test
    void uploadDocument_rethrowsDatabaseException_evenWhenS3RollbackFails() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "guide.pdf", PDF_MIME, "pdf-bytes".getBytes(StandardCharsets.UTF_8));
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());
        when(documentRepository.save(any(Document.class)))
                .thenThrow(new IllegalStateException("DB connection error"));
        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(SdkClientException.create("S3 unreachable during rollback"));

        assertThatThrownBy(() -> documentService.uploadDocument(file))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB connection error");

        verify(s3Client).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    void listDocuments_returnsAllDocumentsOrderedByUploadTime() {
        UUID id = UUID.randomUUID();
        Document doc = Document.builder()
                .id(id)
                .originalFileName("kb.pdf")
                .storedFileName(id + ".pdf")
                .contentType(PDF_MIME)
                .fileSize(128L)
                .storageKey("documents/" + id + ".pdf")
                .uploadedAt(Instant.now())
                .build();
        when(documentRepository.findAllByOrderByUploadedAtDesc()).thenReturn(List.of(doc));

        List<DocumentResponse> result = documentService.listDocuments();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo(id);
        assertThat(result.get(0).originalFileName()).isEqualTo("kb.pdf");
    }

    @Test
    void downloadDocument_streamsBytesFromS3_whenDocumentExists() throws IOException {
        UUID id = UUID.randomUUID();
        byte[] payload = "document-content".getBytes(StandardCharsets.UTF_8);
        Document doc = Document.builder()
                .id(id)
                .originalFileName("manual.pdf")
                .storedFileName(id + ".pdf")
                .contentType(PDF_MIME)
                .fileSize((long) payload.length)
                .storageKey("documents/" + id + ".pdf")
                .uploadedAt(Instant.now())
                .build();
        when(documentRepository.findById(id)).thenReturn(Optional.of(doc));

        ResponseInputStream<GetObjectResponse> s3Stream = new ResponseInputStream<>(
                GetObjectResponse.builder().contentLength((long) payload.length).build(),
                AbortableInputStream.create(new ByteArrayInputStream(payload))
        );
        when(s3Client.getObject(any(GetObjectRequest.class))).thenReturn(s3Stream);

        DocumentDownload download = documentService.downloadDocument(id);

        assertThat(download.originalFileName()).isEqualTo("manual.pdf");
        assertThat(download.contentType()).isEqualTo(PDF_MIME);
        assertThat(download.fileSize()).isEqualTo(payload.length);
        assertThat(download.resource().getInputStream().readAllBytes()).isEqualTo(payload);

        ArgumentCaptor<GetObjectRequest> getCaptor = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(s3Client).getObject(getCaptor.capture());
        assertThat(getCaptor.getValue().bucket()).isEqualTo(TEST_BUCKET);
        assertThat(getCaptor.getValue().key()).isEqualTo(doc.getStorageKey());
    }

    @Test
    void downloadDocument_throwsDocumentNotFoundException_whenDocumentDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(documentRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentService.downloadDocument(id))
                .isInstanceOf(DocumentNotFoundException.class)
                .hasMessageContaining(id.toString());

        verifyNoInteractions(s3Client);
    }

    @Test
    void downloadDocument_throwsDocumentNotFoundException_whenObjectMissingInS3() {
        UUID id = UUID.randomUUID();
        Document doc = Document.builder()
                .id(id)
                .originalFileName("missing.pdf")
                .storedFileName(id + ".pdf")
                .contentType(PDF_MIME)
                .fileSize(10L)
                .storageKey("documents/" + id + ".pdf")
                .uploadedAt(Instant.now())
                .build();
        when(documentRepository.findById(id)).thenReturn(Optional.of(doc));
        when(s3Client.getObject(any(GetObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().statusCode(404).message("No such key").build());

        assertThatThrownBy(() -> documentService.downloadDocument(id))
                .isInstanceOf(DocumentNotFoundException.class)
                .hasMessageContaining(id.toString());
    }

    @Test
    void downloadDocument_throwsStorageOperationException_whenS3Returns500() {
        UUID id = UUID.randomUUID();
        Document doc = Document.builder()
                .id(id)
                .originalFileName("manual.pdf")
                .storedFileName(id + ".pdf")
                .contentType(PDF_MIME)
                .fileSize(10L)
                .storageKey("documents/" + id + ".pdf")
                .uploadedAt(Instant.now())
                .build();
        when(documentRepository.findById(id)).thenReturn(Optional.of(doc));
        when(s3Client.getObject(any(GetObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(500).message("Internal Error").build());

        assertThatThrownBy(() -> documentService.downloadDocument(id))
                .isInstanceOf(StorageOperationException.class)
                .hasMessageContaining("Failed to download");
    }

    @Test
    void downloadDocument_throwsStorageOperationException_whenS3ClientUnreachableOnDownload() {
        UUID id = UUID.randomUUID();
        Document doc = Document.builder()
                .id(id)
                .originalFileName("manual.pdf")
                .storedFileName(id + ".pdf")
                .contentType(PDF_MIME)
                .fileSize(10L)
                .storageKey("documents/" + id + ".pdf")
                .uploadedAt(Instant.now())
                .build();
        when(documentRepository.findById(id)).thenReturn(Optional.of(doc));
        when(s3Client.getObject(any(GetObjectRequest.class)))
                .thenThrow(SdkClientException.create("Connection refused"));

        assertThatThrownBy(() -> documentService.downloadDocument(id))
                .isInstanceOf(StorageOperationException.class)
                .hasMessageContaining("Failed to connect");
    }

    @Test
    void deleteDocument_throwsDocumentNotFoundException_whenDocumentDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(documentRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentService.deleteDocument(id))
                .isInstanceOf(DocumentNotFoundException.class)
                .hasMessageContaining(id.toString());

        verifyNoInteractions(s3Client);
    }

    @Test
    void deleteDocument_deletesFromS3AndRepository_whenDocumentExists() {
        UUID id = UUID.randomUUID();
        Document doc = Document.builder()
                .id(id)
                .originalFileName("old.pdf")
                .storedFileName(id + ".pdf")
                .contentType(PDF_MIME)
                .fileSize(64L)
                .storageKey("documents/" + id + ".pdf")
                .uploadedAt(Instant.now())
                .build();
        when(documentRepository.findById(id)).thenReturn(Optional.of(doc));

        documentService.deleteDocument(id);

        ArgumentCaptor<DeleteObjectRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(deleteCaptor.capture());
        assertThat(deleteCaptor.getValue().bucket()).isEqualTo(TEST_BUCKET);
        assertThat(deleteCaptor.getValue().key()).isEqualTo(doc.getStorageKey());
        verify(documentRepository).delete(doc);
        verify(documentEventPublisher).publishDocumentDeleted(doc);
    }

    @Test
    void deleteDocument_throwsStorageOperationExceptionAndKeepsMetadata_whenS3DeleteFails() {
        UUID id = UUID.randomUUID();
        Document doc = Document.builder()
                .id(id)
                .originalFileName("old.pdf")
                .storedFileName(id + ".pdf")
                .contentType(PDF_MIME)
                .fileSize(64L)
                .storageKey("documents/" + id + ".pdf")
                .uploadedAt(Instant.now())
                .build();
        when(documentRepository.findById(id)).thenReturn(Optional.of(doc));
        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(SdkClientException.create("Connection refused"));

        assertThatThrownBy(() -> documentService.deleteDocument(id))
                .isInstanceOf(StorageOperationException.class)
                .hasMessageContaining("Failed to delete");

        verify(documentRepository, never()).delete(any());
        verifyNoInteractions(documentEventPublisher);
    }

    @Test
    void deleteDocument_throwsStorageOperationExceptionAndKeepsMetadata_whenS3ThrowsS3Exception() {
        UUID id = UUID.randomUUID();
        Document doc = Document.builder()
                .id(id)
                .originalFileName("old.pdf")
                .storedFileName(id + ".pdf")
                .contentType(PDF_MIME)
                .fileSize(64L)
                .storageKey("documents/" + id + ".pdf")
                .uploadedAt(Instant.now())
                .build();
        when(documentRepository.findById(id)).thenReturn(Optional.of(doc));
        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(500).message("S3 delete failure").build());

        assertThatThrownBy(() -> documentService.deleteDocument(id))
                .isInstanceOf(StorageOperationException.class)
                .hasMessageContaining("Failed to delete");

        verify(documentRepository, never()).delete(any());
        verifyNoInteractions(documentEventPublisher);
    }
}
