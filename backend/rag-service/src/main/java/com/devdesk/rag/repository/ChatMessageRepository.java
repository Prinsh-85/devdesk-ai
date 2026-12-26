package com.devdesk.rag.repository;

import com.devdesk.rag.entity.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link ChatMessage} records.
 */
public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

    List<ChatMessage> findBySessionIdOrderByCreatedAtAsc(UUID sessionId);

    Optional<ChatMessage> findByIdAndSessionTenantIdAndSessionUserId(UUID id, UUID tenantId, UUID userId);
}
