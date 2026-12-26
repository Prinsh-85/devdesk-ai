package com.devdesk.notification.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "devdesk.kafka.topics")
public class NotificationKafkaProperties {

    private String ticketCreated = "devdesk.ticket.created";
    private String ticketAssigned = "devdesk.ticket.assigned";
    private String ticketStatusChanged = "devdesk.ticket.status-changed";
    private String ticketCommented = "devdesk.ticket.commented";
    private String userRolesUpdated = "devdesk.user.roles-updated";
}
