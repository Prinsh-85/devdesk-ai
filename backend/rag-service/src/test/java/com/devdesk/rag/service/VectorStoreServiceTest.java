package com.devdesk.rag.service;

import com.devdesk.rag.config.VectorSearchProperties;
import com.devdesk.rag.dto.SimilarChunkResponse;
import com.devdesk.rag.entity.DocumentChunk;
import com.devdesk.rag.exception.InvalidSearchQueryException;
import com.devdesk.rag.exception.VectorStorageException;
import com.devdesk.rag.security.TenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VectorStoreServiceTest {

    private static final UUID TENANT_A = UUID.randomUUID();
    private static final UUID TENANT_B = UUID.randomUUID();
    private static final TenantContext ADMIN_A = new TenantContext(
            UUID.randomUUID(), TENANT_A, "acme", "TENANT",
            Set.of("ADMIN"), Set.of("RAG_SEARCH", "DOCUMENT_DELETE"), 1L);
    private static final TenantContext EMPLOYEE_A = new TenantContext(
            UUID.randomUUID(), TENANT_A, "acme", "TENANT",
            Set.of("EMPLOYEE"), Set.of("RAG_SEARCH"), 1L);

    @Mock
    private VectorStore vectorStore;

    @Mock
    private EmbeddingModel embeddingModel;

    private VectorSearchProperties searchProperties;
    private VectorStoreService vectorStoreService;

    @BeforeEach
    void setUp() {
        searchProperties = new VectorSearchProperties();
        searchProperties.setDefaultTopK(5);
        searchProperties.setMaxTopK(20);
        searchProperties.setSimilarityThreshold(0.2);

        lenient().when(embeddingModel.dimensions()).thenReturn(768);

        vectorStoreService = new VectorStoreService(vectorStore, embeddingModel, searchProperties);
    }

    @Test
    void indexChunks_deletesExistingVectorsFirstAndStoresChunksWithTenantAndRoleMetadata() {
        UUID docId = UUID.randomUUID();
        List<DocumentChunk> chunks = List.of(
                DocumentChunk.builder()
                        .tenantId(TENANT_A)
                        .documentId(docId)
                        .originalFileName("policy.pdf")
                        .pageNumber(1)
                        .chunkIndex(0)
                        .content("Annual leave allowance is 20 days.")
                        .build(),
                DocumentChunk.builder()
                        .tenantId(TENANT_A)
                        .documentId(docId)
                        .originalFileName("policy.pdf")
                        .pageNumber(2)
                        .chunkIndex(1)
                        .content("Submit leave requests through the HR portal.")
                        .build()
        );

        int indexed = vectorStoreService.indexChunks(TENANT_A, docId, chunks, Set.of("ADMIN", "EMPLOYEE"));

        assertThat(indexed).isEqualTo(2);

        InOrder order = inOrder(vectorStore);
        order.verify(vectorStore).delete(any(Filter.Expression.class));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Document>> docsCaptor = ArgumentCaptor.forClass(List.class);
        order.verify(vectorStore).add(docsCaptor.capture());

        List<Document> storedDocs = docsCaptor.getValue();
        assertThat(storedDocs).hasSize(2);
        assertThat(storedDocs.get(0).getId()).isEqualTo(VectorStoreService.deterministicVectorId(docId, 0));
        assertThat(storedDocs.get(0).getText()).isEqualTo("Annual leave allowance is 20 days.");
        assertThat(storedDocs.get(0).getMetadata())
                .containsEntry("tenantId", TENANT_A.toString())
                .containsEntry("documentId", docId.toString())
                .containsEntry("originalFileName", "policy.pdf")
                .containsEntry("pageNumber", 1)
                .containsEntry("chunkIndex", 0)
                .containsEntry("allowedRoles", List.of("ADMIN", "EMPLOYEE"));
    }

    @Test
    void indexChunks_returnsZeroAndSkipsVectorStore_whenChunksEmpty() {
        UUID docId = UUID.randomUUID();

        int indexed = vectorStoreService.indexChunks(TENANT_A, docId, List.of(), Set.of("ADMIN"));

        assertThat(indexed).isZero();
        verifyNoInteractions(vectorStore);
    }

    @Test
    void indexChunks_throwsVectorStorageException_whenAddFails() {
        UUID docId = UUID.randomUUID();
        List<DocumentChunk> chunks = List.of(
                DocumentChunk.builder()
                        .tenantId(TENANT_A)
                        .documentId(docId)
                        .originalFileName("policy.pdf")
                        .pageNumber(1)
                        .chunkIndex(0)
                        .content("Content")
                        .build()
        );
        doThrow(new RuntimeException("Embedding timeout")).when(vectorStore).add(anyList());

        assertThatThrownBy(() -> vectorStoreService.indexChunks(TENANT_A, docId, chunks, Set.of("ADMIN")))
                .isInstanceOf(VectorStorageException.class)
                .hasMessageContaining(docId.toString());
    }

    @Test
    void similaritySearch_enforcesTenantAndRoleFilterAndDefenseInDepthPostFiltering() {
        UUID authorizedDocId = UUID.randomUUID();
        UUID restrictedDocId = UUID.randomUUID();
        UUID crossTenantDocId = UUID.randomUUID();

        Document authorizedMatch = Document.builder()
                .id(VectorStoreService.deterministicVectorId(authorizedDocId, 0))
                .text("Use VPN to reach the staging cluster.")
                .metadata(Map.of(
                        "tenantId", TENANT_A.toString(),
                        "allowedRoles", List.of("ADMIN", "EMPLOYEE"),
                        "documentId", authorizedDocId.toString(),
                        "originalFileName", "vpn.pdf",
                        "pageNumber", 3,
                        "chunkIndex", 0
                ))
                .score(0.91)
                .build();
        Document adminOnlyChunk = Document.builder()
                .id(VectorStoreService.deterministicVectorId(restrictedDocId, 0))
                .text("Executive compensation sheet.")
                .metadata(Map.of(
                        "tenantId", TENANT_A.toString(),
                        "allowedRoles", List.of("ADMIN"),
                        "documentId", restrictedDocId.toString(),
                        "originalFileName", "exec.pdf",
                        "pageNumber", 1,
                        "chunkIndex", 0
                ))
                .score(0.95)
                .build();
        Document otherTenantChunk = Document.builder()
                .id(VectorStoreService.deterministicVectorId(crossTenantDocId, 0))
                .text("Tenant B secret.")
                .metadata(Map.of(
                        "tenantId", TENANT_B.toString(),
                        "allowedRoles", List.of("EMPLOYEE"),
                        "documentId", crossTenantDocId.toString(),
                        "originalFileName", "beta.pdf",
                        "pageNumber", 1,
                        "chunkIndex", 0
                ))
                .score(0.99)
                .build();

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(authorizedMatch, adminOnlyChunk, otherTenantChunk));

        List<SimilarChunkResponse> results = vectorStoreService.similaritySearch(
                EMPLOYEE_A, "how to access staging", null, null);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).documentId()).isEqualTo(authorizedDocId);

        ArgumentCaptor<SearchRequest> requestCaptor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(requestCaptor.capture());
        assertThat(requestCaptor.getValue().getTopK()).isEqualTo(5);
        assertThat(requestCaptor.getValue().getFilterExpression()).isNotNull();
        assertThat(requestCaptor.getValue().getFilterExpression().type()).isEqualTo(Filter.ExpressionType.AND);
    }

    @Test
    void similaritySearch_appliesCustomTopKAndDocumentIdFilter() {
        UUID docId = UUID.randomUUID();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        vectorStoreService.similaritySearch(ADMIN_A, "leave policy", 3, docId);

        ArgumentCaptor<SearchRequest> requestCaptor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(requestCaptor.capture());
        assertThat(requestCaptor.getValue().getTopK()).isEqualTo(3);
        assertThat(requestCaptor.getValue().getFilterExpression()).isNotNull();
        assertThat(requestCaptor.getValue().getFilterExpression().type()).isEqualTo(Filter.ExpressionType.AND);
    }

    @Test
    void similaritySearch_throwsInvalidSearchQueryException_whenQueryBlank() {
        assertThatThrownBy(() -> vectorStoreService.similaritySearch(ADMIN_A, "   ", 5, null))
                .isInstanceOf(InvalidSearchQueryException.class)
                .hasMessageContaining("must not be blank");

        verifyNoInteractions(vectorStore);
    }

    @Test
    void similaritySearch_throwsInvalidSearchQueryException_whenTopKExceedsMax() {
        assertThatThrownBy(() -> vectorStoreService.similaritySearch(ADMIN_A, "valid query", 50, null))
                .isInstanceOf(InvalidSearchQueryException.class)
                .hasMessageContaining("between 1 and 20");

        verifyNoInteractions(vectorStore);
    }

    @Test
    void similaritySearch_throwsVectorStorageException_whenStoreFails() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenThrow(new RuntimeException("pgvector connection failed"));

        assertThatThrownBy(() -> vectorStoreService.similaritySearch(ADMIN_A, "query", 3, null))
                .isInstanceOf(VectorStorageException.class)
                .hasMessageContaining("similarity search");
    }

    @Test
    void deleteDocumentVectors_deletesUsingTenantAndDocumentFilterExpression() {
        UUID docId = UUID.randomUUID();

        vectorStoreService.deleteDocumentVectors(TENANT_A, docId);

        ArgumentCaptor<Filter.Expression> filterCaptor = ArgumentCaptor.forClass(Filter.Expression.class);
        verify(vectorStore).delete(filterCaptor.capture());
        assertThat(filterCaptor.getValue().type()).isEqualTo(Filter.ExpressionType.AND);
    }

    @Test
    void deleteDocumentVectors_throwsVectorStorageException_whenDeleteFails() {
        UUID docId = UUID.randomUUID();
        doThrow(new RuntimeException("pgvector delete error")).when(vectorStore).delete(any(Filter.Expression.class));

        assertThatThrownBy(() -> vectorStoreService.deleteDocumentVectors(TENANT_A, docId))
                .isInstanceOf(VectorStorageException.class)
                .hasMessageContaining(docId.toString());
    }
}
