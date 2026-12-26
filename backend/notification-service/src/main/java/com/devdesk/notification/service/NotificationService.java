package com.devdesk.notification.service;

import com.devdesk.notification.dto.NotificationResponse;
import com.devdesk.notification.dto.UnreadCountResponse;
import com.devdesk.notification.entity.Notification;
import com.devdesk.notification.entity.NotificationType;
import com.devdesk.notification.exception.NotificationNotFoundException;
import com.devdesk.notification.repository.NotificationRepository;
import com.devdesk.notification.security.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Manages tenant- and user-scoped in-app notifications.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;

    @Transactional
    public void recordNotificationIfAbsent(
            UUID tenantId,
            UUID recipientUserId,
            NotificationType type,
            String title,
            String message,
            UUID referenceId,
            String referenceType,
            String eventKey) {
        if (tenantId == null || recipientUserId == null || eventKey == null) {
            return;
        }
        if (notificationRepository.existsByEventKey(eventKey)) {
            log.debug("Skipping duplicate notification eventKey='{}'", eventKey);
            return;
        }

        notificationRepository.save(Notification.builder()
                .tenantId(tenantId)
                .recipientUserId(recipientUserId)
                .type(type)
                .title(title)
                .message(message)
                .referenceId(referenceId)
                .referenceType(referenceType)
                .eventKey(eventKey)
                .read(false)
                .build());
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> listMyNotifications(boolean unreadOnly, TenantContext context) {
        requireUserContext(context);
        List<Notification> items = unreadOnly
                ? notificationRepository.findAllByTenantIdAndRecipientUserIdAndReadFalseOrderByCreatedAtDesc(
                        context.tenantId(), context.userId())
                : notificationRepository.findAllByTenantIdAndRecipientUserIdOrderByCreatedAtDesc(
                        context.tenantId(), context.userId());
        return items.stream().map(NotificationResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse getUnreadCount(TenantContext context) {
        requireUserContext(context);
        return new UnreadCountResponse(
                notificationRepository.countByTenantIdAndRecipientUserIdAndReadFalse(
                        context.tenantId(), context.userId()));
    }

    @Transactional
    public NotificationResponse markAsRead(UUID notificationId, TenantContext context) {
        requireUserContext(context);
        Notification notification = notificationRepository
                .findByIdAndTenantIdAndRecipientUserId(notificationId, context.tenantId(), context.userId())
                .orElseThrow(() -> new NotificationNotFoundException("Notification not found with id: " + notificationId));

        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(Instant.now());
            notification = notificationRepository.save(notification);
        }
        return NotificationResponse.from(notification);
    }

    @Transactional
    public void markAllAsRead(TenantContext context) {
        requireUserContext(context);
        List<Notification> unread = notificationRepository
                .findAllByTenantIdAndRecipientUserIdAndReadFalseOrderByCreatedAtDesc(
                        context.tenantId(), context.userId());
        if (unread.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        unread.forEach(item -> {
            item.setRead(true);
            item.setReadAt(now);
        });
        notificationRepository.saveAll(unread);
    }

    private void requireUserContext(TenantContext context) {
        if (context == null || context.tenantId() == null || context.userId() == null) {
            throw new AccessDeniedException("Authenticated tenant user context is required");
        }
    }
}
