package com.devdesk.rag.controller;

import com.devdesk.rag.dto.SimilarChunkResponse;
import com.devdesk.rag.dto.SimilaritySearchRequest;
import com.devdesk.rag.service.VectorStoreService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for semantic similarity search and vector deletion in pgvector.
 */
@RestController
@RequestMapping("/api/rag/vectors")
@RequiredArgsConstructor
public class VectorSearchController {

    private final VectorStoreService vectorStoreService;

    @GetMapping("/search")
    public ResponseEntity<List<SimilarChunkResponse>> searchGet(
            @RequestParam("query") String query,
            @RequestParam(value = "topK", required = false) Integer topK,
            @RequestParam(value = "documentId", required = false) UUID documentId) {
        return ResponseEntity.ok(vectorStoreService.similaritySearch(query, topK, documentId));
    }

    @PostMapping("/search")
    public ResponseEntity<List<SimilarChunkResponse>> searchPost(
            @Valid @RequestBody SimilaritySearchRequest request) {
        return ResponseEntity.ok(
                vectorStoreService.similaritySearch(request.query(), request.topK(), request.documentId()));
    }

    @DeleteMapping("/{documentId}")
    public ResponseEntity<Void> deleteVectors(@PathVariable UUID documentId) {
        vectorStoreService.deleteDocumentVectors(documentId);
        return ResponseEntity.noContent().build();
    }
}
