package com.devdesk.analytics.repository;

import com.devdesk.analytics.entity.TicketMetricRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketMetricRepository extends JpaRepository<TicketMetricRecord, UUID> {

    List<TicketMetricRecord> findAllByTenantId(UUID tenantId);

    Optional<TicketMetricRecord> findByTicketIdAndTenantId(UUID ticketId, UUID tenantId);
}
