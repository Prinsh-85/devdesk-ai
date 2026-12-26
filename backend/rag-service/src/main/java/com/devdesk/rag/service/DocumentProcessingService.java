package com.devdesk.rag.service;

import com.devdesk.rag.config.ChunkingProperties;
import com.devdesk.rag.dto.DocumentChunkResponse;
import com.devdesk.rag.dto.DocumentProcessingResponse;
import com.devdesk.rag.dto.ExtractedPage;
import com.devdesk.rag.entity.DocumentChunk;
import com.devdesk.rag.exception.DocumentChunksNotFoundException;
import com.devdesk.rag.exception.DocumentExtractionException;
import com.devdesk.rag.exception.EmptyDocumentException;
import com.devdesk.rag.exception.UnsupportedDocumentTypeException;
import com.devdesk.rag.repository.DocumentChunkRepository;
import com.devdesk.rag.security.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Orchestrates tenant-scoped PDF/DOCX text extraction, configurable chunking,
 * PostgreSQL chunk persistence, and pgvector indexing.
 */
@Slf4j
@Service
public class DocumentProcessingService {

    private static final List<String> DEFAULT_ALLOWED_ROLES = List.of("ADMIN", "EMPLOYEE", "SUPPORT_AGENT");

    private final Map<String, DocumentTextExtractor> extractorsByExtension;
    private final TextChunker textChunker;
    private final DocumentChunkRepository documentChunkRepository;
    private final ChunkingProperties chunkingProperties;
    private final VectorStoreService vectorStoreService;

    public DocumentProcessingService(
            List<DocumentTextExtractor> extractors,
            TextChunker textChunker,
            DocumentChunkRepository documentChunkRepository,
            ChunkingProperties chunkingProperties,
            VectorStoreService vectorStoreService) {
        this.extractorsByExtension = extractors.stream()
                .collect(Collectors.toUnmodifiableMap(
                        extractor -> extractor.supportedExtension().toLowerCase(Locale.ROOT),
                        Function.identity()
                ));
        this.textChunker = textChunker;
        this.documentChunkRepository = documentChunkRepository;
        this.chunkingProperties = chunkingProperties;
        this.vectorStoreService = vectorStoreService;
    }

    /**
     * Extracts text from the uploaded PDF/DOCX file, chunks it, and stores tenant-scoped chunks and vectors.
     */
    @Transactional
    public DocumentProcessingResponse processDocument(
            MultipartFile file,
            UUID requestedDocumentId,
            Collection<String> allowedRoles,
            TenantContext context) {
        if (context == null || context.tenantId() == null) {
            throw new AccessDeniedException("Authenticated tenant context is required");
        }
        if (file == null || file.isEmpty()) {
            throw new EmptyDocumentException("Uploaded document must not be empty");
        }
        return processDocument(
                context.tenantId(),
                requestedDocumentId,
                file.getOriginalFilename(),
                file.getContentType(),
                readBytes(file),
                allowedRoles
        );
    }

    /**
     * Extracts text from raw PDF/DOCX bytes (e.g., downloaded from SILO via Kafka event),
     * chunks it, persists tenant-scoped chunks, and indexes vectors in pgvector.
     */
    @Transactional
    public DocumentProcessingResponse processDocument(
            UUID tenantId,
            UUID requestedDocumentId,
            String rawFileName,
            String rawContentType,
            byte[] content,
            Collection<String> allowedRoles) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenantId must not be null");
        }
        if (content == null || content.length == 0) {
            throw new EmptyDocumentException("Uploaded document must not be empty");
        }

        String originalFileName = sanitizeFileName(rawFileName);
        String extension = extractExtension(originalFileName);
        DocumentTextExtractor extractor = extractorsByExtension.get(extension);
        if (extractor == null) {
            throw new UnsupportedDocumentTypeException(
                    "Unsupported file type '.%s'. Only PDF and DOCX files are supported".formatted(extension));
        }

        validateContentType(rawContentType, extractor, extension);

        List<ExtractedPage> pages = extractor.extract(content);
        List<TextChunker.TextChunk> rawChunks = textChunker.chunk(pages);
        if (rawChunks.isEmpty()) {
            throw new EmptyDocumentException("No non-empty text chunks could be produced from document");
        }

        UUID documentId = (requestedDocumentId != null) ? requestedDocumentId : UUID.randomUUID();
        List<String> normalizedRoles = normalizeAllowedRoles(allowedRoles);
        String allowedRolesCsv = String.join(",", normalizedRoles);
        Instant now = Instant.now();

        documentChunkRepository.deleteByTenantIdAndDocumentId(tenantId, documentId);

        List<DocumentChunk> entities = rawChunks.stream()
                .map(chunk -> DocumentChunk.builder()
                        .tenantId(tenantId)
                        .documentId(documentId)
                        .allowedRoles(allowedRolesCsv)
                        .originalFileName(originalFileName)
                        .pageNumber(chunk.pageNumber())
                        .chunkIndex(chunk.chunkIndex())
                        .content(chunk.content())
                        .createdAt(now)
                        .build())
                .toList();

        List<DocumentChunk> savedChunks = documentChunkRepository.saveAll(entities);
        vectorStoreService.indexChunks(tenantId, documentId, savedChunks, Set.copyOf(normalizedRoles));

        List<DocumentChunkResponse> chunkResponses = savedChunks.stream()
                .map(DocumentChunkResponse::from)
                .toList();

        log.info("Processed tenantId='{}', documentId='{}', file='{}', type='{}', pages={}, chunks={}",
                tenantId, documentId, originalFileName, extension, pages.size(), chunkResponses.size());

        return new DocumentProcessingResponse(
                documentId,
                originalFileName,
                extension,
                pages.size(),
                chunkResponses.size(),
                chunkingProperties.getChunkSize(),
                chunkingProperties.getChunkOverlap(),
                chunkResponses
        );
    }

    /**
     * Returns all stored chunks for a document within the caller's tenant if role access is granted.
     */
    @Transactional(readOnly = true)
    public List<DocumentChunkResponse> getChunksByDocumentId(UUID documentId, TenantContext context) {
        if (context == null || context.tenantId() == null) {
            throw new AccessDeniedException("Authenticated tenant context is required");
        }
        List<DocumentChunk> chunks = documentChunkRepository
                .findByTenantIdAndDocumentIdOrderByChunkIndexAsc(context.tenantId(), documentId);
        if (chunks.isEmpty()) {
            throw new DocumentChunksNotFoundException("No processed chunks found for documentId: " + documentId);
        }
        if (!context.canAccessRoles(chunks.get(0).getAllowedRoleSet())) {
            throw new AccessDeniedException("You do not have permission to access chunks for this document");
        }
        return chunks.stream()
                .map(DocumentChunkResponse::from)
                .toList();
    }

    /**
     * Deletes all stored chunks and vectors associated with {@code (tenantId, documentId)}.
     */
    @Transactional
    public void deleteChunksByDocumentId(UUID documentId, TenantContext context) {
        if (context == null || context.tenantId() == null) {
            throw new AccessDeniedException("Authenticated tenant context is required");
        }
        UUID tenantId = context.tenantId();
        if (!documentChunkRepository.existsByTenantIdAndDocumentId(tenantId, documentId)) {
            throw new DocumentChunksNotFoundException("No processed chunks found for documentId: " + documentId);
        }
        vectorStoreService.deleteDocumentVectors(tenantId, documentId);
        documentChunkRepository.deleteByTenantIdAndDocumentId(tenantId, documentId);
        log.info("Deleted chunks and vectors for tenantId='{}', documentId='{}'", tenantId, documentId);
    }

    /**
     * Idempotent tenant-scoped deletion used by async Kafka deletion events.
     */
    @Transactional
    public void deleteDocumentDataIfPresent(UUID tenantId, UUID documentId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenantId must not be null");
        }
        if (documentId == null) {
            throw new IllegalArgumentException("documentId must not be null");
        }
        vectorStoreService.deleteDocumentVectors(tenantId, documentId);
        if (documentChunkRepository.existsByTenantIdAndDocumentId(tenantId, documentId)) {
            documentChunkRepository.deleteByTenantIdAndDocumentId(tenantId, documentId);
        }
        log.info("Completed idempotent chunk and vector cleanup for tenantId='{}', documentId='{}'",
                tenantId, documentId);
    }

    private List<String> normalizeAllowedRoles(Collection<String> requestedRoles) {
        if (requestedRoles == null || requestedRoles.isEmpty()) {
            return DEFAULT_ALLOWED_ROLES;
        }
        List<String> normalized = requestedRoles.stream()
                .filter(StringUtils::hasText)
                .map(r -> r.trim().toUpperCase(Locale.ROOT))
                .distinct()
                .sorted()
                .toList();
        return normalized.isEmpty() ? DEFAULT_ALLOWED_ROLES : normalized;
    }

    private void validateContentType(String rawContentType, DocumentTextExtractor extractor, String extension) {
        if (!StringUtils.hasText(rawContentType)) {
            return;
        }
        int semicolon = rawContentType.indexOf(';');
        String baseMime = (semicolon >= 0 ? rawContentType.substring(0, semicolon) : rawContentType)
                .trim()
                .toLowerCase(Locale.ROOT);
        if (!extractor.expectedContentType().equals(baseMime)) {
            throw new UnsupportedDocumentTypeException(
                    "Content type '%s' does not match '.%s' document (expected '%s')"
                            .formatted(rawContentType, extension, extractor.expectedContentType()));
        }
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new DocumentExtractionException("Failed to read uploaded document bytes", e);
        }
    }

    private String sanitizeFileName(String rawFileName) {
        if (!StringUtils.hasText(rawFileName) || rawFileName.indexOf('\0') >= 0) {
            throw new UnsupportedDocumentTypeException("Uploaded document must have a valid filename");
        }
        String normalized = rawFileName.replace('\\', '/');
        int lastSlash = normalized.lastIndexOf('/');
        String baseName = (lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized).trim();
        if (!StringUtils.hasText(baseName) || ".".equals(baseName) || "..".equals(baseName)) {
            throw new UnsupportedDocumentTypeException("Uploaded document must have a valid filename");
        }
        return baseName;
    }

    private String extractExtension(String fileName) {
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex == fileName.length() - 1) {
            throw new UnsupportedDocumentTypeException("Document must have a .pdf or .docx extension");
        }
        return fileName.substring(dotIndex + 1).toLowerCase(Locale.ROOT);
    }
}
