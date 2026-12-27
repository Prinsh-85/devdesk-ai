package com.devdesk.gateway.security;

import com.devdesk.gateway.config.GatewaySecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(TokenVersionGatewayFilter.class);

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
                    // A cryptographically verified RS256 JWT carrying a strictly higher tokenVersion
                    // indicates a stale cached entry; bypass cache once to reconcile against auth-service.
                    if (tokenVersion > state.tokenVersion()) {
                        return tokenStateClient.refreshTokenState(userId)
                                .map(Optional::of)
                                .defaultIfEmpty(Optional.empty())
                                .flatMap(refreshed -> evaluateState(exchange, chain, tenantId, tokenVersion, refreshed));
                    }
                    return evaluateState(exchange, chain, tenantId, tokenVersion, optState);
                });
    }

    private Mono<Void> evaluateState(
            ServerWebExchange exchange,
            WebFilterChain chain,
            UUID tenantId,
            long tokenVersion,
            Optional<TokenStateClient.TokenState> optState) {
        if (optState.isEmpty()) {
            log.warn("Rejecting request {}: unable to verify active token state", exchange.getRequest().getPath());
            return unauthorized(exchange, "Unable to verify active token state");
        }
        TokenStateClient.TokenState state = optState.get();
        if (!state.enabled()
                || !state.tenantActive()
                || !tenantId.equals(state.tenantId())
                || state.tokenVersion() != tokenVersion) {
            log.warn("Rejecting request {} for userId='{}': enabled={}, tenantActive={}, jwtTenant='{}', stateTenant='{}', jwtVer={}, stateVer={}",
                    exchange.getRequest().getPath(), state.userId(), state.enabled(), state.tenantActive(),
                    tenantId, state.tenantId(), tokenVersion, state.tokenVersion());
            return unauthorized(exchange, "Access token has been revoked or superseded");
        }
        return chain.filter(exchange);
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
