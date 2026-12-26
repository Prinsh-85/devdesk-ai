package com.devdesk.rag.repository;

import com.devdesk.rag.entity.ChatSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link ChatSession} records.
 */
public interface ChatSessionRepository extends JpaRepository<ChatSession, UUID> {

    List<ChatSession> findAllByOrderByUpdatedAtDesc();

    List<ChatSession> findAllByTenantIdAndUserIdOrderByUpdatedAtDesc(UUID tenantId, UUID userId);

    Optional<ChatSession> findByIdAndTenantIdAndUserId(UUID id, UUID tenantId, UUID userId);
}
