package com.devdesk.gateway.security;

import com.devdesk.gateway.config.GatewaySecurityProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TokenVersionGatewayFilterTest {

    @Test
    void refreshesStaleCacheWhenVerifiedJwtHasHigherTokenVersion() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        TokenStateClient tokenStateClient = mock(TokenStateClient.class);

        when(tokenStateClient.fetchTokenState(userId))
                .thenReturn(Mono.just(new TokenStateClient.TokenState(userId, tenantId, true, true, 0L)));
        when(tokenStateClient.refreshTokenState(userId))
                .thenReturn(Mono.just(new TokenStateClient.TokenState(userId, tenantId, true, true, 1L)));

        TokenVersionGatewayFilter filter = new TokenVersionGatewayFilter(new GatewaySecurityProperties(), tokenStateClient);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/documents").build());
        AtomicBoolean forwarded = new AtomicBoolean(false);
        WebFilterChain chain = ex -> {
            forwarded.set(true);
            return Mono.empty();
        };

        Jwt jwt = Jwt.withTokenValue("jwt-v1")
                .header("alg", "RS256")
                .subject(userId.toString())
                .claim("tenant_id", tenantId.toString())
                .claim("ver", 1L)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        StepVerifier.create(filter.filter(exchange, chain)
                        .contextWrite(ReactiveSecurityContextHolder.withAuthentication(new JwtAuthenticationToken(jwt))))
                .verifyComplete();

        assertThat(forwarded).isTrue();
        verify(tokenStateClient).refreshTokenState(userId);
    }

    @Test
    void rejectsSupersededJwtWithoutCallingRefreshTokenState() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        TokenStateClient tokenStateClient = mock(TokenStateClient.class);

        when(tokenStateClient.fetchTokenState(userId))
                .thenReturn(Mono.just(new TokenStateClient.TokenState(userId, tenantId, true, true, 2L)));

        TokenVersionGatewayFilter filter = new TokenVersionGatewayFilter(new GatewaySecurityProperties(), tokenStateClient);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/documents").build());
        WebFilterChain chain = ex -> Mono.empty();

        Jwt jwt = Jwt.withTokenValue("jwt-v1")
                .header("alg", "RS256")
                .subject(userId.toString())
                .claim("tenant_id", tenantId.toString())
                .claim("ver", 1L)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        StepVerifier.create(filter.filter(exchange, chain)
                        .contextWrite(ReactiveSecurityContextHolder.withAuthentication(new JwtAuthenticationToken(jwt))))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        verify(tokenStateClient, never()).refreshTokenState(userId);
    }
}
