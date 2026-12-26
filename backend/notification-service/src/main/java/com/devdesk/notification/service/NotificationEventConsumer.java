package com.devdesk.notification.service;

import com.devdesk.notification.entity.NotificationType;
import com.devdesk.notification.event.TicketAssignedEvent;
import com.devdesk.notification.event.TicketCommentedEvent;
import com.devdesk.notification.event.TicketCreatedEvent;
import com.devdesk.notification.event.TicketStatusChangedEvent;
import com.devdesk.notification.event.UserRolesUpdatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumes tenant-scoped Kafka ticket events and creates in-app notifications.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationEventConsumer {

    private static final JsonMapper JSON_MAPPER = JsonMapper.shared();
    private static final String REF_TICKET = "TICKET";

    private final NotificationService notificationService;

    @KafkaListener(
            topics = "${devdesk.kafka.topics.ticket-created:devdesk.ticket.created}",
            groupId = "${spring.kafka.consumer.group-id:notification-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onTicketCreated(String payload) {
        TicketCreatedEvent event = parseEvent(payload, TicketCreatedEvent.class, "ticket-created");
        if (event == null || event.tenantId() == null || event.ticketId() == null || event.createdBy() == null) {
            log.warn("Ignoring invalid or tenant-less ticket-created event");
            return;
        }
        notificationService.recordNotificationIfAbsent(
                event.tenantId(),
                event.createdBy(),
                NotificationType.TICKET_CREATED,
                "Ticket " + event.ticketNumber() + " created",
                "Your support ticket '" + event.title() + "' has been opened with priority " + event.priority() + ".",
                event.ticketId(),
                REF_TICKET,
                "ticket-created:" + event.ticketId() + ":" + event.createdBy()
        );
    }

    @KafkaListener(
            topics = "${devdesk.kafka.topics.ticket-assigned:devdesk.ticket.assigned}",
            groupId = "${spring.kafka.consumer.group-id:notification-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onTicketAssigned(String payload) {
        TicketAssignedEvent event = parseEvent(payload, TicketAssignedEvent.class, "ticket-assigned");
        if (event == null || event.tenantId() == null || event.ticketId() == null || event.assignedTo() == null) {
            log.warn("Ignoring invalid or tenant-less ticket-assigned event");
            return;
        }
        String timestampSuffix = event.assignedAt() != null ? event.assignedAt().toString() : "now";
        notificationService.recordNotificationIfAbsent(
                event.tenantId(),
                event.assignedTo(),
                NotificationType.TICKET_ASSIGNED,
                "Assigned ticket " + event.ticketNumber(),
                "Support ticket '" + event.title() + "' has been assigned to you.",
                event.ticketId(),
                REF_TICKET,
                "ticket-assigned-agent:" + event.ticketId() + ":" + event.assignedTo() + ":" + timestampSuffix
        );

        if (event.createdBy() != null && !event.createdBy().equals(event.assignedTo())) {
            notificationService.recordNotificationIfAbsent(
                    event.tenantId(),
                    event.createdBy(),
                    NotificationType.TICKET_ASSIGNED,
                    "Ticket " + event.ticketNumber() + " assigned",
                    "Your ticket '" + event.title() + "' is now assigned to a support agent.",
                    event.ticketId(),
                    REF_TICKET,
                    "ticket-assigned-creator:" + event.ticketId() + ":" + event.createdBy() + ":" + timestampSuffix
            );
        }
    }

    @KafkaListener(
            topics = "${devdesk.kafka.topics.ticket-status-changed:devdesk.ticket.status-changed}",
            groupId = "${spring.kafka.consumer.group-id:notification-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onTicketStatusChanged(String payload) {
        TicketStatusChangedEvent event = parseEvent(payload, TicketStatusChangedEvent.class, "ticket-status-changed");
        if (event == null || event.tenantId() == null || event.ticketId() == null || event.createdBy() == null) {
            log.warn("Ignoring invalid or tenant-less ticket-status-changed event");
            return;
        }
        String timestampSuffix = event.changedAt() != null ? event.changedAt().toString() : "now";
        if (!event.createdBy().equals(event.changedBy())) {
            notificationService.recordNotificationIfAbsent(
                    event.tenantId(),
                    event.createdBy(),
                    NotificationType.TICKET_STATUS_CHANGED,
                    "Ticket " + event.ticketNumber() + " is now " + event.newStatus(),
                    "Status updated from " + event.previousStatus() + " to " + event.newStatus() + ".",
                    event.ticketId(),
                    REF_TICKET,
                    "ticket-status:" + event.ticketId() + ":" + event.createdBy() + ":" + event.newStatus() + ":" + timestampSuffix
            );
        }
    }

    @KafkaListener(
            topics = "${devdesk.kafka.topics.ticket-commented:devdesk.ticket.commented}",
            groupId = "${spring.kafka.consumer.group-id:notification-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onTicketCommented(String payload) {
        TicketCommentedEvent event = parseEvent(payload, TicketCommentedEvent.class, "ticket-commented");
        if (event == null || event.tenantId() == null || event.ticketId() == null || event.commentId() == null) {
            log.warn("Ignoring invalid or tenant-less ticket-commented event");
            return;
        }
        if (!event.internalNote() && event.createdBy() != null && !event.createdBy().equals(event.authorId())) {
            notificationService.recordNotificationIfAbsent(
                    event.tenantId(),
                    event.createdBy(),
                    NotificationType.TICKET_COMMENTED,
                    "New reply on " + event.ticketNumber(),
                    "A new reply was posted on '" + event.title() + "'.",
                    event.ticketId(),
                    REF_TICKET,
                    "ticket-comment:" + event.commentId() + ":" + event.createdBy()
            );
        }
        if (event.assignedTo() != null && !event.assignedTo().equals(event.authorId())) {
            notificationService.recordNotificationIfAbsent(
                    event.tenantId(),
                    event.assignedTo(),
                    NotificationType.TICKET_COMMENTED,
                    "New comment on " + event.ticketNumber(),
                    "A new comment was posted on '" + event.title() + "'.",
                    event.ticketId(),
                    REF_TICKET,
                    "ticket-comment:" + event.commentId() + ":" + event.assignedTo()
            );
        }
    }

    @KafkaListener(
            topics = "${devdesk.kafka.topics.user-roles-updated:devdesk.user.roles-updated}",
            groupId = "${spring.kafka.consumer.group-id:notification-service-group}",
            autoStartup = "${spring.kafka.listener.auto-startup:true}"
    )
    public void onUserRolesUpdated(String payload) {
        UserRolesUpdatedEvent event = parseEvent(payload, UserRolesUpdatedEvent.class, "user-roles-updated");
        if (event == null || event.tenantId() == null || event.userId() == null) {
            log.warn("Ignoring invalid or tenant-less user-roles-updated event");
            return;
        }
        String roleSummary = (event.roles() != null && !event.roles().isEmpty())
                ? String.join(", ", event.roles())
                : "updated";
        notificationService.recordNotificationIfAbsent(
                event.tenantId(),
                event.userId(),
                NotificationType.ROLE_UPDATED,
                "Access roles updated",
                "Your workspace access roles were updated to: " + roleSummary + ".",
                event.userId(),
                "USER",
                "user-roles-updated:" + event.userId() + ":" + event.tokenVersion()
        );
    }

    private <T> T parseEvent(String payload, Class<T> eventType, String label) {
        if (!StringUtils.hasText(payload)) {
            return null;
        }
        try {
            return JSON_MAPPER.readValue(payload, eventType);
        } catch (JacksonException ex) {
            log.error("Failed to deserialize Kafka {} event", label, ex);
            return null;
        }
    }
}
