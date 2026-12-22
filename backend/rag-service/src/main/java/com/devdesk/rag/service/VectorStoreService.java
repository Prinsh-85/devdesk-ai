package com.devdesk.rag.service;

import com.devdesk.rag.config.VectorSearchProperties;
import com.devdesk.rag.dto.SimilarChunkResponse;
import com.devdesk.rag.entity.DocumentChunk;
import com.devdesk.rag.exception.InvalidSearchQueryException;
import com.devdesk.rag.exception.VectorStorageException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Manages embedding generation via Spring AI {@link EmbeddingModel} and vector persistence/retrieval
 * in PostgreSQL pgvector via {@link VectorStore}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VectorStoreService {

    static final String METADATA_DOCUMENT_ID = "documentId";
    static final String METADATA_ORIGINAL_FILE_NAME = "originalFileName";
    static final String METADATA_PAGE_NUMBER = "pageNumber";
    static final String METADATA_CHUNK_INDEX = "chunkIndex";

    private final VectorStore vectorStore;
    private final EmbeddingModel embeddingModel;
    private final VectorSearchProperties searchProperties;

    /**
     * Replaces any existing vectors for {@code documentId} and stores fresh embeddings for all chunks.
     *
     * @return number of chunk vectors stored
     */
    public int indexChunks(UUID documentId, List<DocumentChunk> chunks) {
        if (documentId == null) {
            throw new IllegalArgumentException("documentId must not be null");
        }
        if (chunks == null || chunks.isEmpty()) {
            log.info("No chunks provided for vector indexing for documentId='{}'", documentId);
            return 0;
        }

        // Delete existing vectors for this document first so reprocessing never leaves duplicates or stale chunks.
        deleteDocumentVectors(documentId);

        List<Document> vectorDocuments = chunks.stream()
                .map(chunk -> toSpringAiDocument(documentId, chunk))
                .toList();

        try {
            int dimensions = resolveModelDimensions();
            log.info("Generating embeddings (dimensions={}) and indexing {} chunks for documentId='{}'",
                    dimensions, vectorDocuments.size(), documentId);

            vectorStore.add(vectorDocuments);

            log.info("Successfully stored {} vector embeddings in pgvector for documentId='{}'",
                    vectorDocuments.size(), documentId);
            return vectorDocuments.size();
        } catch (RuntimeException ex) {
            log.error("Failed to generate embeddings or store vectors for documentId='{}'", documentId, ex);
            throw new VectorStorageException(
                    "Failed to generate embeddings or store vectors for documentId: " + documentId, ex);
        }
    }

    /**
     * Executes a similarity search in pgvector using configurable topK and optional documentId filter.
     */
    public List<SimilarChunkResponse> similaritySearch(String query, Integer requestedTopK, UUID documentIdFilter) {
        if (!StringUtils.hasText(query)) {
            throw new InvalidSearchQueryException("Search query must not be blank");
        }

        int topK = (requestedTopK != null) ? requestedTopK : searchProperties.getDefaultTopK();
        if (topK < 1 || topK > searchProperties.getMaxTopK()) {
            throw new InvalidSearchQueryException(
                    "topK (%d) must be between 1 and %d".formatted(topK, searchProperties.getMaxTopK()));
        }

        SearchRequest.Builder builder = SearchRequest.builder()
                .query(query.trim())
                .topK(topK)
                .similarityThreshold(searchProperties.getSimilarityThreshold());

        if (documentIdFilter != null) {
            builder.filterExpression(buildDocumentIdFilter(documentIdFilter));
        }

        try {
            List<Document> matches = vectorStore.similaritySearch(builder.build());
            if (matches == null || matches.isEmpty()) {
                return List.of();
            }

            log.debug("Similarity search returned {} matches (topK={}, documentIdFilter={})",
                    matches.size(), topK, documentIdFilter);

            return matches.stream()
                    .map(this::toSimilarChunkResponse)
                    .toList();
        } catch (RuntimeException ex) {
            log.error("Similarity search failed (topK={}, documentIdFilter={})", topK, documentIdFilter, ex);
            throw new VectorStorageException("Failed to execute vector similarity search", ex);
        }
    }

    /**
     * Deletes all vectors associated with {@code documentId} from pgvector.
     */
    public void deleteDocumentVectors(UUID documentId) {
        if (documentId == null) {
            throw new IllegalArgumentException("documentId must not be null");
        }

        try {
            vectorStore.delete(buildDocumentIdFilter(documentId));
            log.info("Deleted vectors from pgvector for documentId='{}'", documentId);
        } catch (RuntimeException ex) {
            log.error("Failed to delete vectors from pgvector for documentId='{}'", documentId, ex);
            throw new VectorStorageException(
                    "Failed to delete stored vectors for documentId: " + documentId, ex);
        }
    }

    /**
     * Generates a deterministic UUID string per (documentId, chunkIndex) pair for idempotent vector IDs.
     */
    static String deterministicVectorId(UUID documentId, int chunkIndex) {
        String seed = documentId + ":" + chunkIndex;
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private Document toSpringAiDocument(UUID documentId, DocumentChunk chunk) {
        Map<String, Object> metadata = Map.of(
                METADATA_DOCUMENT_ID, documentId.toString(),
                METADATA_ORIGINAL_FILE_NAME, chunk.getOriginalFileName(),
                METADATA_PAGE_NUMBER, chunk.getPageNumber(),
                METADATA_CHUNK_INDEX, chunk.getChunkIndex()
        );

        return Document.builder()
                .id(deterministicVectorId(documentId, chunk.getChunkIndex()))
                .text(chunk.getContent())
                .metadata(metadata)
                .build();
    }

    private Filter.Expression buildDocumentIdFilter(UUID documentId) {
        return new FilterExpressionBuilder()
                .eq(METADATA_DOCUMENT_ID, documentId.toString())
                .build();
    }

    private SimilarChunkResponse toSimilarChunkResponse(Document document) {
        Map<String, Object> metadata = document.getMetadata() != null ? document.getMetadata() : Map.of();
        UUID documentId = parseUuid(metadata.get(METADATA_DOCUMENT_ID));
        String originalFileName = metadata.get(METADATA_ORIGINAL_FILE_NAME) != null
                ? metadata.get(METADATA_ORIGINAL_FILE_NAME).toString()
                : null;
        Integer pageNumber = parseInteger(metadata.get(METADATA_PAGE_NUMBER));
        Integer chunkIndex = parseInteger(metadata.get(METADATA_CHUNK_INDEX));

        return new SimilarChunkResponse(
                document.getId(),
                documentId,
                originalFileName,
                pageNumber,
                chunkIndex,
                document.getText(),
                document.getScore(),
                metadata
        );
    }

    private int resolveModelDimensions() {
        try {
            return embeddingModel.dimensions();
        } catch (RuntimeException ex) {
            return -1;
        }
    }

    private UUID parseUuid(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value.toString());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private Integer parseInteger(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(value.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
