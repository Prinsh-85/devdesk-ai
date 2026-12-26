package com.devdesk.notification.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RS256 JWT verification settings for notification-service.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "notification.security")
public class NotificationSecurityProperties {

    private String issuer = "devdesk-ai-auth";
    private String jwksUri = "http://127.0.0.1:8081/api/auth/.well-known/jwks.json";
    private String publicKeyPem;
}
