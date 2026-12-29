package com.devdesk.ticket.repository;

import com.devdesk.ticket.entity.TicketLink;
import com.devdesk.ticket.entity.TicketRelationshipType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Tenant-aware JPA repository for {@link TicketLink} relationships.
 */
public interface TicketLinkRepository extends JpaRepository<TicketLink, UUID> {

    boolean existsByTenantIdAndSourceTicketIdAndTargetTicketIdAndRelationshipType(
            UUID tenantId, UUID sourceTicketId, UUID targetTicketId, TicketRelationshipType relationshipType);

    List<TicketLink> findByTenantIdAndSourceTicketIdOrderByCreatedAtDesc(UUID tenantId, UUID sourceTicketId);

    List<TicketLink> findByTenantIdAndTargetTicketIdOrderByCreatedAtDesc(UUID tenantId, UUID targetTicketId);
}
