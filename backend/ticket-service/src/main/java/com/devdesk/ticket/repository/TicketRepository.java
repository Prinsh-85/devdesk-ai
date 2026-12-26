package com.devdesk.ticket.repository;

import com.devdesk.ticket.entity.Ticket;
import com.devdesk.ticket.entity.TicketStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-aware JPA repository for {@link Ticket} entities.
 */
public interface TicketRepository extends JpaRepository<Ticket, UUID> {

    Optional<Ticket> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Ticket> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    List<Ticket> findAllByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, TicketStatus status);

    List<Ticket> findAllByTenantIdAndCreatedByOrderByCreatedAtDesc(UUID tenantId, UUID createdBy);

    List<Ticket> findAllByTenantIdAndCreatedByOrTenantIdAndAssignedToOrderByCreatedAtDesc(
            UUID tenantId1, UUID createdBy, UUID tenantId2, UUID assignedTo);
}
