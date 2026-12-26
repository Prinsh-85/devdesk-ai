package com.devdesk.auth.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "devdesk.kafka.topics")
public class AuthKafkaProperties {

    private String userRolesUpdated = "devdesk.user.roles-updated";
}
