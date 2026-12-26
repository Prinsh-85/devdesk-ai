package com.devdesk.analytics.repository;

import com.devdesk.analytics.entity.DocumentMetricRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentMetricRepository extends JpaRepository<DocumentMetricRecord, UUID> {

    List<DocumentMetricRecord> findAllByTenantIdAndDeletedFalse(UUID tenantId);

    Optional<DocumentMetricRecord> findByDocumentIdAndTenantId(UUID documentId, UUID tenantId);
}
