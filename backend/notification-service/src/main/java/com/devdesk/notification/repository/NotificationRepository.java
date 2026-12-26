package com.devdesk.notification.repository;

import com.devdesk.notification.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    List<Notification> findAllByTenantIdAndRecipientUserIdOrderByCreatedAtDesc(UUID tenantId, UUID recipientUserId);

    List<Notification> findAllByTenantIdAndRecipientUserIdAndReadFalseOrderByCreatedAtDesc(
            UUID tenantId, UUID recipientUserId);

    long countByTenantIdAndRecipientUserIdAndReadFalse(UUID tenantId, UUID recipientUserId);

    Optional<Notification> findByIdAndTenantIdAndRecipientUserId(UUID id, UUID tenantId, UUID recipientUserId);

    boolean existsByEventKey(String eventKey);
}
