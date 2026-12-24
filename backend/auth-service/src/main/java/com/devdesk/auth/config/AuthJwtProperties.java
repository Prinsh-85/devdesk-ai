package com.devdesk.auth.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Configuration properties for RS256 access tokens and refresh tokens.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "auth.jwt")
public class AuthJwtProperties {

    @NotBlank(message = "auth.jwt.issuer must not be blank")
    private String issuer = "devdesk-ai-auth";

    @NotBlank(message = "auth.jwt.key-id must not be blank")
    private String keyId = "devdesk-rs256-1";

    @NotNull(message = "auth.jwt.access-token-ttl must not be null")
    private Duration accessTokenTtl = Duration.ofMinutes(15);

    @NotNull(message = "auth.jwt.refresh-token-ttl must not be null")
    private Duration refreshTokenTtl = Duration.ofDays(7);

    /**
     * Optional PEM-encoded PKCS#8 RSA private key loaded from environment variables.
     */
    private String privateKeyPem;

    /**
     * Optional PEM-encoded X.509 RSA public key loaded from environment variables.
     */
    private String publicKeyPem;
}
