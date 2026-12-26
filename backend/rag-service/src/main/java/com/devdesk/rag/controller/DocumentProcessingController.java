package com.devdesk.rag.controller;

import com.devdesk.rag.dto.DocumentChunkResponse;
import com.devdesk.rag.dto.DocumentProcessingResponse;
import com.devdesk.rag.security.TenantContext;
import com.devdesk.rag.service.DocumentProcessingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for tenant-scoped document text extraction, chunking, and chunk management.
 */
@RestController
@RequestMapping("/api/rag/documents")
@RequiredArgsConstructor
public class DocumentProcessingController {

    private final DocumentProcessingService documentProcessingService;

    @PostMapping(value = "/process", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('DOCUMENT_UPLOAD')")
    public ResponseEntity<DocumentProcessingResponse> processDocument(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "documentId", required = false) UUID documentId,
            @RequestParam(value = "allowedRoles", required = false) List<String> allowedRoles,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        DocumentProcessingResponse response =
                documentProcessingService.processDocument(file, documentId, allowedRoles, context);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{documentId}/chunks")
    @PreAuthorize("hasAuthority('DOCUMENT_READ')")
    public ResponseEntity<List<DocumentChunkResponse>> getDocumentChunks(
            @PathVariable UUID documentId,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(documentProcessingService.getChunksByDocumentId(documentId, context));
    }

    @DeleteMapping("/{documentId}/chunks")
    @PreAuthorize("hasAuthority('DOCUMENT_DELETE')")
    public ResponseEntity<Void> deleteDocumentChunks(
            @PathVariable UUID documentId,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        documentProcessingService.deleteChunksByDocumentId(documentId, context);
        return ResponseEntity.noContent().build();
    }
}
