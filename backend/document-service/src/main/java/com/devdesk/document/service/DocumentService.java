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
import com.devdesk.document.security.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.InputStreamResource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Handles tenant-scoped document validation, object storage operations against SILO (S3),
 * and metadata persistence in PostgreSQL.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentService {

    private static final String PDF_CONTENT_TYPE = "application/pdf";
    private static final String DOCX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final Map<String, String> ALLOWED_EXTENSION_TO_MIME = Map.of(
            "pdf", PDF_CONTENT_TYPE,
            "docx", DOCX_CONTENT_TYPE
    );
    private static final Set<String> DEFAULT_ALLOWED_ROLES = Set.of("ADMIN", "EMPLOYEE", "SUPPORT_AGENT");
    private static final Pattern ROLE_NAME_PATTERN = Pattern.compile("^[A-Z0-9_-]{2,80}$");

    private final DocumentRepository documentRepository;
    private final S3Client s3Client;
    private final S3Properties s3Properties;
    private final DocumentUploadProperties uploadProperties;
    private final DocumentEventPublisher documentEventPublisher;

    /**
     * Validates a PDF or DOCX upload, stores its bytes under a tenant-prefixed SILO key,
     * and saves tenant-scoped metadata in PostgreSQL.
     */
    public DocumentResponse uploadDocument(MultipartFile file, List<String> allowedRoles, TenantContext context) {
        requireTenantContext(context);
        if (file == null || file.isEmpty()) {
            throw new InvalidDocumentException("Uploaded file must not be empty");
        }

        long maxBytes = uploadProperties.getMaxFileSize().toBytes();
        if (file.getSize() > maxBytes) {
            throw new DocumentTooLargeException(
                    "File size (%d bytes) exceeds maximum allowed limit (%d bytes)"
                            .formatted(file.getSize(), maxBytes));
        }

        String originalFileName = sanitizeFileName(file.getOriginalFilename());
        String extension = extractExtension(originalFileName);
        String expectedMimeType = ALLOWED_EXTENSION_TO_MIME.get(extension);
        if (expectedMimeType == null) {
            throw new InvalidDocumentException(
                    "Unsupported file type '.%s'. Only PDF and DOCX files are allowed".formatted(extension));
        }

        String normalizedContentType = normalizeMimeType(file.getContentType());
        if (!expectedMimeType.equals(normalizedContentType)) {
            throw new InvalidDocumentException(
                    "Content type '%s' does not match '.%s' file (expected '%s')"
                            .formatted(file.getContentType(), extension, expectedMimeType));
        }

        Set<String> normalizedRoles = normalizeAllowedRoles(allowedRoles);

        byte[] content = readFileBytes(file);
        if (content.length == 0) {
            throw new InvalidDocumentException("Uploaded file must not be empty");
        }
        if (content.length > maxBytes) {
            throw new DocumentTooLargeException(
                    "File size (%d bytes) exceeds maximum allowed limit (%d bytes)"
                            .formatted(content.length, maxBytes));
        }

        String storedFileName = UUID.randomUUID() + "." + extension;
        String storageKey = buildTenantStorageKey(context.tenantId(), storedFileName);
        String bucket = s3Properties.getBucket();

        uploadToS3(bucket, storageKey, expectedMimeType, content);

        Document document = Document.builder()
                .tenantId(context.tenantId())
                .uploadedBy(context.userId())
                .allowedRoles(new LinkedHashSet<>(normalizedRoles))
                .originalFileName(originalFileName)
                .storedFileName(storedFileName)
                .contentType(expectedMimeType)
                .fileSize((long) content.length)
                .storageKey(storageKey)
                .uploadedAt(Instant.now())
                .build();

        try {
            Document saved = documentRepository.save(document);
            log.info("Uploaded document id='{}', tenantId='{}', file='{}', size={} bytes, key='{}'",
                    saved.getId(), saved.getTenantId(), saved.getOriginalFileName(),
                    saved.getFileSize(), saved.getStorageKey());
            documentEventPublisher.publishDocumentUploaded(saved, bucket);
            return DocumentResponse.from(saved);
        } catch (RuntimeException ex) {
            log.error("Failed to save metadata for storageKey='{}'; rolling back S3 object", storageKey, ex);
            deleteFromS3Quietly(bucket, storageKey);
            throw ex;
        }
    }

    /**
     * Lists uploaded documents in the caller's tenant that the caller's roles are authorized to read.
     */
    @Transactional(readOnly = true)
    public List<DocumentResponse> listDocuments(TenantContext context) {
        requireTenantContext(context);
        return documentRepository.findAllByTenantIdOrderByUploadedAtDesc(context.tenantId())
                .stream()
                .filter(document -> context.canAccessRoles(document.getAllowedRoles()))
                .map(DocumentResponse::from)
                .toList();
    }

    /**
     * Streams a stored document's bytes and metadata from SILO after verifying tenant and role authorization.
     */
    public DocumentDownload downloadDocument(UUID id, TenantContext context) {
        requireTenantContext(context);
        Document document = findTenantDocumentOrThrow(id, context.tenantId());
        if (!context.canAccessRoles(document.getAllowedRoles())) {
            throw new AccessDeniedException("You do not have permission to access this document");
        }
        String bucket = s3Properties.getBucket();

        try {
            GetObjectRequest getRequest = GetObjectRequest.builder()
                    .bucket(bucket)
                    .key(document.getStorageKey())
                    .build();

            ResponseInputStream<GetObjectResponse> s3Stream = s3Client.getObject(getRequest);
            log.info("Streaming document id='{}', tenantId='{}', key='{}'",
                    id, context.tenantId(), document.getStorageKey());

            return new DocumentDownload(
                    document.getOriginalFileName(),
                    document.getContentType(),
                    document.getFileSize(),
                    new InputStreamResource(s3Stream)
            );
        } catch (NoSuchKeyException e) {
            throw new DocumentNotFoundException("Document content not found in storage for id: " + id);
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                throw new DocumentNotFoundException("Document content not found in storage for id: " + id);
            }
            log.error("S3 error downloading document id='{}', key='{}' (status={})",
                    id, document.getStorageKey(), e.statusCode(), e);
            throw new StorageOperationException("Failed to download document from object storage", e);
        } catch (SdkClientException e) {
            log.error("Client error reaching S3 while downloading document id='{}', key='{}'",
                    id, document.getStorageKey(), e);
            throw new StorageOperationException("Failed to connect to object storage during download", e);
        }
    }

    /**
     * Deletes a tenant-owned document from both SILO object storage and PostgreSQL.
     */
    public void deleteDocument(UUID id, TenantContext context) {
        requireTenantContext(context);
        Document document = findTenantDocumentOrThrow(id, context.tenantId());
        String bucket = s3Properties.getBucket();

        try {
            DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(document.getStorageKey())
                    .build();
            s3Client.deleteObject(deleteRequest);
        } catch (S3Exception | SdkClientException e) {
            log.error("Failed to delete S3 object key='{}' for document id='{}'",
                    document.getStorageKey(), id, e);
            throw new StorageOperationException("Failed to delete document from object storage", e);
        }

        documentRepository.delete(document);
        log.info("Deleted document id='{}', tenantId='{}', key='{}'",
                id, context.tenantId(), document.getStorageKey());
        documentEventPublisher.publishDocumentDeleted(document);
    }

    public static String buildTenantStorageKey(UUID tenantId, String storedFileName) {
        return "tenants/" + tenantId + "/documents/" + storedFileName;
    }

    private Document findTenantDocumentOrThrow(UUID id, UUID tenantId) {
        return documentRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new DocumentNotFoundException("Document not found with id: " + id));
    }

    private void requireTenantContext(TenantContext context) {
        if (context == null || context.tenantId() == null || context.userId() == null) {
            throw new AccessDeniedException("Authenticated tenant context is required");
        }
    }

    private Set<String> normalizeAllowedRoles(List<String> requestedRoles) {
        if (requestedRoles == null || requestedRoles.isEmpty()) {
            return DEFAULT_ALLOWED_ROLES;
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String role : requestedRoles) {
            if (!StringUtils.hasText(role)) {
                continue;
            }
            String candidate = role.trim().toUpperCase(Locale.ROOT);
            if (!ROLE_NAME_PATTERN.matcher(candidate).matches()) {
                throw new InvalidDocumentException("Invalid allowed role name: " + role);
            }
            normalized.add(candidate);
        }
        return normalized.isEmpty() ? DEFAULT_ALLOWED_ROLES : Set.copyOf(normalized);
    }

    private void uploadToS3(String bucket, String storageKey, String contentType, byte[] content) {
        try {
            PutObjectRequest putRequest = PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(storageKey)
                    .contentType(contentType)
                    .contentLength((long) content.length)
                    .build();

            s3Client.putObject(putRequest, RequestBody.fromBytes(content));
        } catch (S3Exception | SdkClientException e) {
            log.error("Failed to upload object key='{}' to bucket='{}'", storageKey, bucket, e);
            throw new StorageOperationException("Failed to upload document to object storage", e);
        }
    }

    private void deleteFromS3Quietly(String bucket, String storageKey) {
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(storageKey)
                    .build());
        } catch (Exception ex) {
            log.warn("Best-effort rollback delete failed for S3 object key='{}'", storageKey, ex);
        }
    }

    private byte[] readFileBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new StorageOperationException("Failed to read uploaded file content", e);
        }
    }

    private String sanitizeFileName(String rawFileName) {
        if (!StringUtils.hasText(rawFileName) || rawFileName.indexOf('\0') >= 0) {
            throw new InvalidDocumentException("Uploaded file must have a valid filename");
        }
        String normalized = rawFileName.replace('\\', '/');
        int lastSlash = normalized.lastIndexOf('/');
        String baseName = (lastSlash >= 0) ? normalized.substring(lastSlash + 1) : normalized;
        baseName = baseName.trim();

        if (!StringUtils.hasText(baseName) || ".".equals(baseName) || "..".equals(baseName)) {
            throw new InvalidDocumentException("Uploaded file must have a valid filename");
        }
        return baseName;
    }

    private String extractExtension(String fileName) {
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex == fileName.length() - 1) {
            throw new InvalidDocumentException("File must have a .pdf or .docx extension");
        }
        return fileName.substring(dotIndex + 1).toLowerCase(Locale.ROOT);
    }

    private String normalizeMimeType(String contentType) {
        if (!StringUtils.hasText(contentType)) {
            return "";
        }
        int semicolonIndex = contentType.indexOf(';');
        String baseMime = (semicolonIndex >= 0) ? contentType.substring(0, semicolonIndex) : contentType;
        return baseMime.trim().toLowerCase(Locale.ROOT);
    }
}
