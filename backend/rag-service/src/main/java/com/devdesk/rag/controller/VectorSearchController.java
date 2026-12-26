package com.devdesk.rag.controller;

import com.devdesk.rag.dto.SimilarChunkResponse;
import com.devdesk.rag.dto.SimilaritySearchRequest;
import com.devdesk.rag.security.TenantContext;
import com.devdesk.rag.service.VectorStoreService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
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
 * REST endpoints for tenant- and role-isolated semantic similarity search and vector deletion.
 */
@RestController
@RequestMapping("/api/rag/vectors")
@RequiredArgsConstructor
public class VectorSearchController {

    private final VectorStoreService vectorStoreService;

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('RAG_SEARCH')")
    public ResponseEntity<List<SimilarChunkResponse>> searchGet(
            @RequestParam("query") String query,
            @RequestParam(value = "topK", required = false) Integer topK,
            @RequestParam(value = "documentId", required = false) UUID documentId,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(vectorStoreService.similaritySearch(context, query, topK, documentId));
    }

    @PostMapping("/search")
    @PreAuthorize("hasAuthority('RAG_SEARCH')")
    public ResponseEntity<List<SimilarChunkResponse>> searchPost(
            @Valid @RequestBody SimilaritySearchRequest request,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(
                vectorStoreService.similaritySearch(context, request.query(), request.topK(), request.documentId()));
    }

    @DeleteMapping("/{documentId}")
    @PreAuthorize("hasAuthority('DOCUMENT_DELETE')")
    public ResponseEntity<Void> deleteVectors(
            @PathVariable UUID documentId,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        vectorStoreService.deleteDocumentVectors(context.tenantId(), documentId);
        return ResponseEntity.noContent().build();
    }
}
