package com.devdesk.document.repository;

import com.devdesk.document.entity.Document;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Document} metadata.
 */
public interface DocumentRepository extends JpaRepository<Document, UUID> {

    List<Document> findAllByOrderByUploadedAtDesc();

    List<Document> findAllByTenantIdOrderByUploadedAtDesc(UUID tenantId);

    Optional<Document> findByIdAndTenantId(UUID id, UUID tenantId);
}
