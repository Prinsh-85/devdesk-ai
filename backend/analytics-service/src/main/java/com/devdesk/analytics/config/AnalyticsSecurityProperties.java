package com.devdesk.analytics.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "analytics.security")
public class AnalyticsSecurityProperties {

    private String issuer = "devdesk-ai-auth";
    private String jwksUri = "http://127.0.0.1:8081/api/auth/.well-known/jwks.json";
    private String publicKeyPem;
}
