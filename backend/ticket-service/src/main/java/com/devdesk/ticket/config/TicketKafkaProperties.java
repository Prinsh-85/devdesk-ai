package com.devdesk.ticket.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Kafka topic names for ticket lifecycle business events.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "devdesk.kafka.topics")
public class TicketKafkaProperties {

    private String ticketCreated = "devdesk.ticket.created";
    private String ticketAssigned = "devdesk.ticket.assigned";
    private String ticketStatusChanged = "devdesk.ticket.status-changed";
    private String ticketCommented = "devdesk.ticket.commented";
}
