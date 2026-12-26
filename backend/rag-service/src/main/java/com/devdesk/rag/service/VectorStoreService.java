package com.devdesk.rag.service;

import com.devdesk.rag.config.VectorSearchProperties;
import com.devdesk.rag.dto.SimilarChunkResponse;
import com.devdesk.rag.entity.DocumentChunk;
import com.devdesk.rag.exception.InvalidSearchQueryException;
import com.devdesk.rag.exception.VectorStorageException;
import com.devdesk.rag.security.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Manages embedding generation via Spring AI {@link EmbeddingModel} and tenant/role-isolated
 * vector persistence and retrieval in PostgreSQL pgvector via {@link VectorStore}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VectorStoreService {

    static final String METADATA_TENANT_ID = "tenantId";
    static final String METADATA_ALLOWED_ROLES = "allowedRoles";
    static final String METADATA_DOCUMENT_ID = "documentId";
    static final String METADATA_ORIGINAL_FILE_NAME = "originalFileName";
    static final String METADATA_PAGE_NUMBER = "pageNumber";
    static final String METADATA_CHUNK_INDEX = "chunkIndex";
    private static final List<String> DEFAULT_ALLOWED_ROLES = List.of("ADMIN", "EMPLOYEE", "SUPPORT_AGENT");

    private final VectorStore vectorStore;
    private final EmbeddingModel embeddingModel;
    private final VectorSearchProperties searchProperties;

    /**
     * Replaces any existing vectors for {@code (tenantId, documentId)} and stores fresh embeddings
     * tagged with {@code tenantId} and {@code allowedRoles} metadata.
     *
     * @return number of chunk vectors stored
     */
    public int indexChunks(
            UUID tenantId,
            UUID documentId,
            List<DocumentChunk> chunks,
            Collection<String> allowedRoles) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenantId must not be null");
        }
        if (documentId == null) {
            throw new IllegalArgumentException("documentId must not be null");
        }
        if (chunks == null || chunks.isEmpty()) {
            log.info("No chunks provided for vector indexing for tenantId='{}', documentId='{}'",
                    tenantId, documentId);
            return 0;
        }

        List<String> normalizedRoles = normalizeRolesList(allowedRoles);

        // Delete existing vectors for this (tenantId, documentId) pair first so reprocessing stays idempotent.
        deleteDocumentVectors(tenantId, documentId);

        List<Document> vectorDocuments = chunks.stream()
                .map(chunk -> toSpringAiDocument(tenantId, documentId, chunk, normalizedRoles))
                .toList();

        try {
            int dimensions = resolveModelDimensions();
            log.info("Generating embeddings (dimensions={}) and indexing {} chunks for tenantId='{}', documentId='{}'",
                    dimensions, vectorDocuments.size(), tenantId, documentId);

            vectorStore.add(vectorDocuments);

            log.info("Successfully stored {} vector embeddings in pgvector for tenantId='{}', documentId='{}'",
                    vectorDocuments.size(), tenantId, documentId);
            return vectorDocuments.size();
        } catch (RuntimeException ex) {
            log.error("Failed to generate embeddings or store vectors for tenantId='{}', documentId='{}'",
                    tenantId, documentId, ex);
            throw new VectorStorageException(
                    "Failed to generate embeddings or store vectors for documentId: " + documentId, ex);
        }
    }

    /**
     * Executes a tenant- and role-filtered similarity search in pgvector.
     */
    public List<SimilarChunkResponse> similaritySearch(
            TenantContext context,
            String query,
            Integer requestedTopK,
            UUID documentIdFilter) {
        if (context == null || context.tenantId() == null) {
            throw new AccessDeniedException("Authenticated tenant context is required");
        }
        if (!StringUtils.hasText(query)) {
            throw new InvalidSearchQueryException("Search query must not be blank");
        }

        int topK = (requestedTopK != null) ? requestedTopK : searchProperties.getDefaultTopK();
        if (topK < 1 || topK > searchProperties.getMaxTopK()) {
            throw new InvalidSearchQueryException(
                    "topK (%d) must be between 1 and %d".formatted(topK, searchProperties.getMaxTopK()));
        }

        if (!context.isTenantAdmin() && (context.roles() == null || context.roles().isEmpty())) {
            return List.of();
        }

        Filter.Expression filterExpression = buildSearchFilter(
                context.tenantId(), context.roles(), context.isTenantAdmin(), documentIdFilter);

        SearchRequest searchRequest = SearchRequest.builder()
                .query(query.trim())
                .topK(topK)
                .similarityThreshold(searchProperties.getSimilarityThreshold())
                .filterExpression(filterExpression)
                .build();

        try {
            List<Document> matches = vectorStore.similaritySearch(searchRequest);
            if (matches == null || matches.isEmpty()) {
                return List.of();
            }

            List<SimilarChunkResponse> authorized = matches.stream()
                    .filter(doc -> matchesTenantAndRole(doc, context))
                    .map(this::toSimilarChunkResponse)
                    .toList();

            log.debug("Similarity search returned {} authorized matches (tenantId='{}', topK={}, documentIdFilter={})",
                    authorized.size(), context.tenantId(), topK, documentIdFilter);
            return authorized;
        } catch (RuntimeException ex) {
            log.error("Similarity search failed (tenantId='{}', topK={}, documentIdFilter={})",
                    context.tenantId(), topK, documentIdFilter, ex);
            throw new VectorStorageException("Failed to execute vector similarity search", ex);
        }
    }

    /**
     * Deletes all vectors belonging strictly to {@code (tenantId, documentId)} from pgvector.
     */
    public void deleteDocumentVectors(UUID tenantId, UUID documentId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenantId must not be null");
        }
        if (documentId == null) {
            throw new IllegalArgumentException("documentId must not be null");
        }

        try {
            vectorStore.delete(buildTenantAndDocumentIdFilter(tenantId, documentId));
            log.info("Deleted vectors from pgvector for tenantId='{}', documentId='{}'", tenantId, documentId);
        } catch (RuntimeException ex) {
            log.error("Failed to delete vectors from pgvector for tenantId='{}', documentId='{}'",
                    tenantId, documentId, ex);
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

    Filter.Expression buildSearchFilter(
            UUID tenantId,
            Collection<String> roles,
            boolean isTenantAdmin,
            UUID documentIdFilter) {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        FilterExpressionBuilder.Op op = b.eq(METADATA_TENANT_ID, tenantId.toString());

        if (documentIdFilter != null) {
            op = b.and(op, b.eq(METADATA_DOCUMENT_ID, documentIdFilter.toString()));
        }

        if (!isTenantAdmin) {
            List<Object> roleValues = roles.stream()
                    .filter(StringUtils::hasText)
                    .map(r -> (Object) r.trim().toUpperCase(Locale.ROOT))
                    .distinct()
                    .sorted()
                    .toList();
            op = b.and(op, b.in(METADATA_ALLOWED_ROLES, roleValues));
        }

        return op.build();
    }

    private Document toSpringAiDocument(
            UUID tenantId,
            UUID documentId,
            DocumentChunk chunk,
            List<String> allowedRoles) {
        Map<String, Object> metadata = Map.of(
                METADATA_TENANT_ID, tenantId.toString(),
                METADATA_ALLOWED_ROLES, allowedRoles,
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

    private Filter.Expression buildTenantAndDocumentIdFilter(UUID tenantId, UUID documentId) {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        return b.and(
                b.eq(METADATA_TENANT_ID, tenantId.toString()),
                b.eq(METADATA_DOCUMENT_ID, documentId.toString())
        ).build();
    }

    private boolean matchesTenantAndRole(Document document, TenantContext context) {
        Map<String, Object> metadata = document.getMetadata() != null ? document.getMetadata() : Map.of();
        UUID chunkTenantId = parseUuid(metadata.get(METADATA_TENANT_ID));
        if (!context.tenantId().equals(chunkTenantId)) {
            return false;
        }
        if (context.isTenantAdmin()) {
            return true;
        }
        Object rawAllowedRoles = metadata.get(METADATA_ALLOWED_ROLES);
        if (rawAllowedRoles instanceof Collection<?> collection) {
            Set<String> allowed = new LinkedHashSet<>();
            for (Object entry : collection) {
                if (entry != null) {
                    allowed.add(entry.toString().trim().toUpperCase(Locale.ROOT));
                }
            }
            return context.canAccessRoles(allowed);
        }
        return false;
    }

    private List<String> normalizeRolesList(Collection<String> requestedRoles) {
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
