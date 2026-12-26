package com.devdesk.notification.service;

import com.devdesk.notification.entity.NotificationType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class NotificationEventConsumerTest {

    @Mock
    private NotificationService notificationService;

    private NotificationEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new NotificationEventConsumer(notificationService);
    }

    @Test
    void onTicketAssigned_notifiesAgentAndCreatorWithinTenant() {
        UUID ticketId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID creatorId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        String payload = """
                {
                  "ticketId": "%s",
                  "tenantId": "%s",
                  "ticketNumber": "TKT-101",
                  "title": "VPN issue",
                  "createdBy": "%s",
                  "assignedTo": "%s",
                  "assignedBy": "%s",
                  "assignedAt": "2026-12-26T08:00:00Z"
                }
                """.formatted(ticketId, tenantId, creatorId, agentId, adminId);

        consumer.onTicketAssigned(payload);

        verify(notificationService).recordNotificationIfAbsent(
                eq(tenantId), eq(agentId), eq(NotificationType.TICKET_ASSIGNED),
                anyString(), anyString(), eq(ticketId), eq("TICKET"), anyString());
        verify(notificationService).recordNotificationIfAbsent(
                eq(tenantId), eq(creatorId), eq(NotificationType.TICKET_ASSIGNED),
                anyString(), anyString(), eq(ticketId), eq("TICKET"), anyString());
    }

    @Test
    void onTicketCommented_doesNotNotifyCreatorForInternalNotesAndIgnoresMissingTenant() {
        UUID ticketId = UUID.randomUUID();
        UUID commentId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID creatorId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();

        String internalPayload = """
                {
                  "ticketId": "%s",
                  "commentId": "%s",
                  "tenantId": "%s",
                  "ticketNumber": "TKT-101",
                  "title": "VPN issue",
                  "authorId": "%s",
                  "createdBy": "%s",
                  "assignedTo": "%s",
                  "internalNote": true,
                  "createdAt": "2026-12-26T08:00:00Z"
                }
                """.formatted(ticketId, commentId, tenantId, agentId, creatorId, agentId);

        consumer.onTicketCommented(internalPayload);

        verify(notificationService, never()).recordNotificationIfAbsent(
                eq(tenantId), eq(creatorId), eq(NotificationType.TICKET_COMMENTED),
                anyString(), anyString(), eq(ticketId), eq("TICKET"), anyString());

        consumer.onTicketCreated("{\"ticketId\":\"" + ticketId + "\"}");
        verifyNoInteractions(notificationService);
    }

    @Test
    void onUserRolesUpdated_recordsRoleUpdatedNotification() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        String payload = """
                {
                  "userId": "%s",
                  "tenantId": "%s",
                  "roles": ["EMPLOYEE", "SUPPORT_AGENT"],
                  "tokenVersion": 2,
                  "updatedAt": "2026-12-26T10:00:00Z"
                }
                """.formatted(userId, tenantId);

        consumer.onUserRolesUpdated(payload);

        verify(notificationService).recordNotificationIfAbsent(
                eq(tenantId), eq(userId), eq(NotificationType.ROLE_UPDATED),
                eq("Access roles updated"),
                eq("Your workspace access roles were updated to: EMPLOYEE, SUPPORT_AGENT."),
                eq(userId), eq("USER"), eq("user-roles-updated:" + userId + ":2"));
    }
}
