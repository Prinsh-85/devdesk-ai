package com.devdesk.gateway.security;

import com.devdesk.gateway.config.GatewaySecurityProperties;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * Verifies that an authenticated JWT's {@code ver} (tokenVersion), {@code tenant_id}, and active state
 * match auth-service, failing closed with HTTP 401 when tokens have been invalidated by role or tenant updates.
 */
@Component
public class TokenVersionGatewayFilter implements WebFilter {

    private final GatewaySecurityProperties properties;
    private final TokenStateClient tokenStateClient;

    public TokenVersionGatewayFilter(GatewaySecurityProperties properties, TokenStateClient tokenStateClient) {
        this.properties = properties;
        this.tokenStateClient = tokenStateClient;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (!properties.isTokenStateCheckEnabled()) {
            return chain.filter(exchange);
        }

        return ReactiveSecurityContextHolder.getContext()
                .map(ctx -> ctx.getAuthentication())
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .flatMap(optAuth -> optAuth
                        .map(jwtAuth -> validateTokenState(exchange, chain, jwtAuth))
                        .orElseGet(() -> chain.filter(exchange)));
    }

    private Mono<Void> validateTokenState(
            ServerWebExchange exchange,
            WebFilterChain chain,
            JwtAuthenticationToken jwtAuth) {
        Jwt jwt = jwtAuth.getToken();
        UUID userId;
        UUID tenantId;
        long tokenVersion;
        try {
            userId = UUID.fromString(jwt.getSubject());
            tenantId = UUID.fromString(jwt.getClaimAsString("tenant_id"));
            Number ver = jwt.getClaim("ver");
            tokenVersion = (ver != null) ? ver.longValue() : -1L;
        } catch (RuntimeException ex) {
            return unauthorized(exchange, "Malformed JWT identity claims");
        }

        return tokenStateClient.fetchTokenState(userId)
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .flatMap(optState -> {
                    if (optState.isEmpty()) {
                        return unauthorized(exchange, "Unable to verify active token state");
                    }
                    TokenStateClient.TokenState state = optState.get();
                    if (!state.enabled()
                            || !state.tenantActive()
                            || !tenantId.equals(state.tenantId())
                            || state.tokenVersion() != tokenVersion) {
                        return unauthorized(exchange, "Access token has been revoked or superseded");
                    }
                    return chain.filter(exchange);
                });
    }

    private Mono<Void> unauthorized(ServerWebExchange exchange, String message) {
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"%s\"}"
                .formatted(message.replace("\"", "'"));
        DataBuffer buffer = exchange.getResponse().bufferFactory()
                .wrap(body.getBytes(StandardCharsets.UTF_8));
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }
}
