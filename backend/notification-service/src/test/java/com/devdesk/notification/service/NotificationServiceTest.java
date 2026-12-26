package com.devdesk.notification.service;

import com.devdesk.notification.dto.NotificationResponse;
import com.devdesk.notification.entity.Notification;
import com.devdesk.notification.entity.NotificationType;
import com.devdesk.notification.exception.NotificationNotFoundException;
import com.devdesk.notification.repository.NotificationRepository;
import com.devdesk.notification.security.TenantContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    private static final UUID TENANT_A = UUID.randomUUID();
    private static final UUID USER_A = UUID.randomUUID();
    private static final TenantContext CTX_A = new TenantContext(
            USER_A, TENANT_A, "acme", Set.of("EMPLOYEE"), Set.of("NOTIFICATION_READ"));

    @Mock
    private NotificationRepository notificationRepository;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void recordNotificationIfAbsent_deduplicatesByEventKey() {
        when(notificationRepository.existsByEventKey("evt-1")).thenReturn(false, true);

        notificationService.recordNotificationIfAbsent(
                TENANT_A, USER_A, NotificationType.TICKET_CREATED,
                "Title", "Body", UUID.randomUUID(), "TICKET", "evt-1");
        notificationService.recordNotificationIfAbsent(
                TENANT_A, USER_A, NotificationType.TICKET_CREATED,
                "Title", "Body", UUID.randomUUID(), "TICKET", "evt-1");

        verify(notificationRepository, org.mockito.Mockito.times(1)).save(any(Notification.class));
    }

    @Test
    void markAsRead_updatesOwnedNotificationAndThrowsNotFoundForOtherTenantOrUser() {
        UUID notifId = UUID.randomUUID();
        Notification item = Notification.builder()
                .id(notifId)
                .tenantId(TENANT_A)
                .recipientUserId(USER_A)
                .type(NotificationType.TICKET_ASSIGNED)
                .title("Assigned")
                .message("Ticket assigned")
                .eventKey("k1")
                .read(false)
                .createdAt(Instant.now())
                .build();

        when(notificationRepository.findByIdAndTenantIdAndRecipientUserId(notifId, TENANT_A, USER_A))
                .thenReturn(Optional.of(item));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        NotificationResponse response = notificationService.markAsRead(notifId, CTX_A);
        assertThat(response.read()).isTrue();
        assertThat(response.readAt()).isNotNull();

        UUID missingId = UUID.randomUUID();
        when(notificationRepository.findByIdAndTenantIdAndRecipientUserId(missingId, TENANT_A, USER_A))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> notificationService.markAsRead(missingId, CTX_A))
                .isInstanceOf(NotificationNotFoundException.class);
    }

    @Test
    void markAllAsRead_updatesOnlyUnreadForTenantAndUser() {
        Notification unread = Notification.builder()
                .id(UUID.randomUUID())
                .tenantId(TENANT_A)
                .recipientUserId(USER_A)
                .type(NotificationType.TICKET_COMMENTED)
                .title("Reply")
                .message("New reply")
                .eventKey("k2")
                .read(false)
                .createdAt(Instant.now())
                .build();
        when(notificationRepository.findAllByTenantIdAndRecipientUserIdAndReadFalseOrderByCreatedAtDesc(TENANT_A, USER_A))
                .thenReturn(List.of(unread));

        notificationService.markAllAsRead(CTX_A);

        assertThat(unread.isRead()).isTrue();
        verify(notificationRepository).saveAll(List.of(unread));
        verify(notificationRepository, never()).findAll();
    }
}
