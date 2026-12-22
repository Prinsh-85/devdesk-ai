package com.devdesk.rag.service;

import com.devdesk.rag.config.VectorSearchProperties;
import com.devdesk.rag.dto.SimilarChunkResponse;
import com.devdesk.rag.entity.DocumentChunk;
import com.devdesk.rag.exception.InvalidSearchQueryException;
import com.devdesk.rag.exception.VectorStorageException;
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
    void indexChunks_deletesExistingVectorsFirstAndStoresChunksWithMetadata() {
        UUID docId = UUID.randomUUID();
        List<DocumentChunk> chunks = List.of(
                DocumentChunk.builder()
                        .documentId(docId)
                        .originalFileName("policy.pdf")
                        .pageNumber(1)
                        .chunkIndex(0)
                        .content("Annual leave allowance is 20 days.")
                        .build(),
                DocumentChunk.builder()
                        .documentId(docId)
                        .originalFileName("policy.pdf")
                        .pageNumber(2)
                        .chunkIndex(1)
                        .content("Submit leave requests through the HR portal.")
                        .build()
        );

        int indexed = vectorStoreService.indexChunks(docId, chunks);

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
                .containsEntry("documentId", docId.toString())
                .containsEntry("originalFileName", "policy.pdf")
                .containsEntry("pageNumber", 1)
                .containsEntry("chunkIndex", 0);
        assertThat(storedDocs.get(1).getId()).isEqualTo(VectorStoreService.deterministicVectorId(docId, 1));
    }

    @Test
    void indexChunks_returnsZeroAndSkipsVectorStore_whenChunksEmpty() {
        UUID docId = UUID.randomUUID();

        int indexed = vectorStoreService.indexChunks(docId, List.of());

        assertThat(indexed).isZero();
        verifyNoInteractions(vectorStore);
    }

    @Test
    void indexChunks_throwsVectorStorageException_whenAddFails() {
        UUID docId = UUID.randomUUID();
        List<DocumentChunk> chunks = List.of(
                DocumentChunk.builder()
                        .documentId(docId)
                        .originalFileName("policy.pdf")
                        .pageNumber(1)
                        .chunkIndex(0)
                        .content("Content")
                        .build()
        );
        doThrow(new RuntimeException("Embedding timeout")).when(vectorStore).add(anyList());

        assertThatThrownBy(() -> vectorStoreService.indexChunks(docId, chunks))
                .isInstanceOf(VectorStorageException.class)
                .hasMessageContaining(docId.toString());
    }

    @Test
    void similaritySearch_usesDefaultTopKAndMapsMetadata() {
        UUID docId = UUID.randomUUID();
        Document matched = Document.builder()
                .id(VectorStoreService.deterministicVectorId(docId, 0))
                .text("Use VPN to reach the staging cluster.")
                .metadata(Map.of(
                        "documentId", docId.toString(),
                        "originalFileName", "vpn.pdf",
                        "pageNumber", 3,
                        "chunkIndex", 0
                ))
                .score(0.91)
                .build();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(matched));

        List<SimilarChunkResponse> results = vectorStoreService.similaritySearch("how to access staging", null, null);

        assertThat(results).hasSize(1);
        SimilarChunkResponse item = results.get(0);
        assertThat(item.documentId()).isEqualTo(docId);
        assertThat(item.originalFileName()).isEqualTo("vpn.pdf");
        assertThat(item.pageNumber()).isEqualTo(3);
        assertThat(item.chunkIndex()).isEqualTo(0);
        assertThat(item.score()).isEqualTo(0.91);

        ArgumentCaptor<SearchRequest> requestCaptor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(requestCaptor.capture());
        assertThat(requestCaptor.getValue().getTopK()).isEqualTo(5);
        assertThat(requestCaptor.getValue().getSimilarityThreshold()).isEqualTo(0.2);
        assertThat(requestCaptor.getValue().getFilterExpression()).isNull();
    }

    @Test
    void similaritySearch_appliesCustomTopKAndDocumentIdFilter() {
        UUID docId = UUID.randomUUID();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        vectorStoreService.similaritySearch("leave policy", 3, docId);

        ArgumentCaptor<SearchRequest> requestCaptor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(requestCaptor.capture());
        assertThat(requestCaptor.getValue().getTopK()).isEqualTo(3);
        assertThat(requestCaptor.getValue().getFilterExpression()).isNotNull();
    }

    @Test
    void similaritySearch_throwsInvalidSearchQueryException_whenQueryBlank() {
        assertThatThrownBy(() -> vectorStoreService.similaritySearch("   ", 5, null))
                .isInstanceOf(InvalidSearchQueryException.class)
                .hasMessageContaining("must not be blank");

        verifyNoInteractions(vectorStore);
    }

    @Test
    void similaritySearch_throwsInvalidSearchQueryException_whenTopKExceedsMax() {
        assertThatThrownBy(() -> vectorStoreService.similaritySearch("valid query", 50, null))
                .isInstanceOf(InvalidSearchQueryException.class)
                .hasMessageContaining("between 1 and 20");

        verifyNoInteractions(vectorStore);
    }

    @Test
    void similaritySearch_throwsVectorStorageException_whenStoreFails() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenThrow(new RuntimeException("pgvector connection failed"));

        assertThatThrownBy(() -> vectorStoreService.similaritySearch("query", 3, null))
                .isInstanceOf(VectorStorageException.class)
                .hasMessageContaining("similarity search");
    }

    @Test
    void deleteDocumentVectors_deletesUsingFilterExpression() {
        UUID docId = UUID.randomUUID();

        vectorStoreService.deleteDocumentVectors(docId);

        ArgumentCaptor<Filter.Expression> filterCaptor = ArgumentCaptor.forClass(Filter.Expression.class);
        verify(vectorStore).delete(filterCaptor.capture());
        assertThat(filterCaptor.getValue().type()).isEqualTo(Filter.ExpressionType.EQ);
    }

    @Test
    void deleteDocumentVectors_throwsVectorStorageException_whenDeleteFails() {
        UUID docId = UUID.randomUUID();
        doThrow(new RuntimeException("pgvector delete error")).when(vectorStore).delete(any(Filter.Expression.class));

        assertThatThrownBy(() -> vectorStoreService.deleteDocumentVectors(docId))
                .isInstanceOf(VectorStorageException.class)
                .hasMessageContaining(docId.toString());
    }
}
