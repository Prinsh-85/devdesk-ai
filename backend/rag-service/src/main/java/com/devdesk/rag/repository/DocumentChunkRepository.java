package com.devdesk.rag.repository;

import com.devdesk.rag.entity.DocumentChunk;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link DocumentChunk} records.
 */
public interface DocumentChunkRepository extends JpaRepository<DocumentChunk, UUID> {

    List<DocumentChunk> findByDocumentIdOrderByChunkIndexAsc(UUID documentId);

    List<DocumentChunk> findByTenantIdAndDocumentIdOrderByChunkIndexAsc(UUID tenantId, UUID documentId);

    void deleteByDocumentId(UUID documentId);

    void deleteByTenantIdAndDocumentId(UUID tenantId, UUID documentId);

    boolean existsByDocumentId(UUID documentId);

    boolean existsByTenantIdAndDocumentId(UUID tenantId, UUID documentId);
}
