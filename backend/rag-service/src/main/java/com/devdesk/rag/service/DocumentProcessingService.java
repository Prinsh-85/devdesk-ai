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
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Orchestrates PDF/DOCX text extraction, configurable chunking, and persistence in PostgreSQL.
 */
@Slf4j
@Service
public class DocumentProcessingService {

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
     * Extracts text from the uploaded PDF/DOCX file, chunks it, and stores the chunks in PostgreSQL.
     */
    @Transactional
    public DocumentProcessingResponse processDocument(MultipartFile file, UUID requestedDocumentId) {
        if (file == null || file.isEmpty()) {
            throw new EmptyDocumentException("Uploaded document must not be empty");
        }
        return processDocument(
                requestedDocumentId,
                file.getOriginalFilename(),
                file.getContentType(),
                readBytes(file)
        );
    }

    /**
     * Extracts text from raw PDF/DOCX bytes (e.g., downloaded from SILO via Kafka event),
     * chunks it, persists chunks, and indexes vectors in pgvector.
     */
    @Transactional
    public DocumentProcessingResponse processDocument(
            UUID requestedDocumentId,
            String rawFileName,
            String rawContentType,
            byte[] content) {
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
        Instant now = Instant.now();

        documentChunkRepository.deleteByDocumentId(documentId);

        List<DocumentChunk> entities = rawChunks.stream()
                .map(chunk -> DocumentChunk.builder()
                        .documentId(documentId)
                        .originalFileName(originalFileName)
                        .pageNumber(chunk.pageNumber())
                        .chunkIndex(chunk.chunkIndex())
                        .content(chunk.content())
                        .createdAt(now)
                        .build())
                .toList();

        List<DocumentChunk> savedChunks = documentChunkRepository.saveAll(entities);
        vectorStoreService.indexChunks(documentId, savedChunks);

        List<DocumentChunkResponse> chunkResponses = savedChunks.stream()
                .map(DocumentChunkResponse::from)
                .toList();

        log.info("Processed documentId='{}', file='{}', type='{}', pages={}, chunks={}",
                documentId, originalFileName, extension, pages.size(), chunkResponses.size());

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
     * Returns all stored chunks for a document ordered by chunk index.
     */
    @Transactional(readOnly = true)
    public List<DocumentChunkResponse> getChunksByDocumentId(UUID documentId) {
        List<DocumentChunk> chunks = documentChunkRepository.findByDocumentIdOrderByChunkIndexAsc(documentId);
        if (chunks.isEmpty()) {
            throw new DocumentChunksNotFoundException("No processed chunks found for documentId: " + documentId);
        }
        return chunks.stream()
                .map(DocumentChunkResponse::from)
                .toList();
    }

    /**
     * Deletes all stored chunks associated with the given document ID.
     */
    @Transactional
    public void deleteChunksByDocumentId(UUID documentId) {
        if (!documentChunkRepository.existsByDocumentId(documentId)) {
            throw new DocumentChunksNotFoundException("No processed chunks found for documentId: " + documentId);
        }
        vectorStoreService.deleteDocumentVectors(documentId);
        documentChunkRepository.deleteByDocumentId(documentId);
        log.info("Deleted chunks and vectors for documentId='{}'", documentId);
    }

    /**
     * Idempotent deletion used by async Kafka deletion events so missing chunks do not fail cleanup.
     */
    @Transactional
    public void deleteDocumentDataIfPresent(UUID documentId) {
        if (documentId == null) {
            throw new IllegalArgumentException("documentId must not be null");
        }
        vectorStoreService.deleteDocumentVectors(documentId);
        if (documentChunkRepository.existsByDocumentId(documentId)) {
            documentChunkRepository.deleteByDocumentId(documentId);
        }
        log.info("Completed idempotent chunk and vector cleanup for documentId='{}'", documentId);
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
