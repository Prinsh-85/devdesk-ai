package com.devdesk.gateway.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Security properties for RS256 JWT verification and token-version enforcement in API Gateway.
 */
@Validated
@ConfigurationProperties(prefix = "gateway.security")
public class GatewaySecurityProperties {

    @NotBlank(message = "gateway.security.issuer must not be blank")
    private String issuer = "devdesk-ai-auth";

    @NotBlank(message = "gateway.security.jwks-uri must not be blank")
    private String jwksUri = "http://127.0.0.1:8081/api/auth/.well-known/jwks.json";

    private String publicKeyPem;

    private boolean tokenStateCheckEnabled = true;

    @NotBlank(message = "gateway.security.token-state-base-uri must not be blank")
    private String tokenStateBaseUri = "http://127.0.0.1:8081/api/auth/internal/token-state";

    private boolean tokenStateCacheEnabled = true;

    private Duration tokenStateCacheTtl = Duration.ofMinutes(5);

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public String getJwksUri() {
        return jwksUri;
    }

    public void setJwksUri(String jwksUri) {
        this.jwksUri = jwksUri;
    }

    public String getPublicKeyPem() {
        return publicKeyPem;
    }

    public void setPublicKeyPem(String publicKeyPem) {
        this.publicKeyPem = publicKeyPem;
    }

    public boolean isTokenStateCheckEnabled() {
        return tokenStateCheckEnabled;
    }

    public void setTokenStateCheckEnabled(boolean tokenStateCheckEnabled) {
        this.tokenStateCheckEnabled = tokenStateCheckEnabled;
    }

    public String getTokenStateBaseUri() {
        return tokenStateBaseUri;
    }

    public void setTokenStateBaseUri(String tokenStateBaseUri) {
        this.tokenStateBaseUri = tokenStateBaseUri;
    }

    public boolean isTokenStateCacheEnabled() {
        return tokenStateCacheEnabled;
    }

    public void setTokenStateCacheEnabled(boolean tokenStateCacheEnabled) {
        this.tokenStateCacheEnabled = tokenStateCacheEnabled;
    }

    public Duration getTokenStateCacheTtl() {
        return tokenStateCacheTtl;
    }

    public void setTokenStateCacheTtl(Duration tokenStateCacheTtl) {
        this.tokenStateCacheTtl = tokenStateCacheTtl;
    }
}
