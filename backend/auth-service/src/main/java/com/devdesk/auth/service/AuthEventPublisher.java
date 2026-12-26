package com.devdesk.auth.service;

import com.devdesk.auth.config.AuthKafkaProperties;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.event.UserRolesUpdatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;

/**
 * Publishes best-effort asynchronous identity and RBAC lifecycle events to Kafka.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthEventPublisher {

    private static final JsonMapper JSON_MAPPER = JsonMapper.shared();

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final AuthKafkaProperties kafkaProperties;

    public void publishUserRolesUpdated(User user, List<String> activeRoles) {
        String topic = kafkaProperties.getUserRolesUpdated();
        String key = user.getId().toString();
        UserRolesUpdatedEvent event = new UserRolesUpdatedEvent(
                user.getId(),
                user.getTenantId(),
                activeRoles,
                user.getTokenVersion(),
                Instant.now()
        );
        try {
            String json = JSON_MAPPER.writeValueAsString(event);
            kafkaTemplate.send(topic, key, json)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Failed to publish Kafka event topic='{}', key='{}'", topic, key, ex);
                        } else if (result != null && result.getRecordMetadata() != null) {
                            log.debug("Published Kafka event topic='{}', key='{}', offset={}",
                                    topic, key, result.getRecordMetadata().offset());
                        }
                    });
        } catch (RuntimeException ex) {
            log.error("Error dispatching Kafka event topic='{}', key='{}'", topic, key, ex);
        }
    }
}
