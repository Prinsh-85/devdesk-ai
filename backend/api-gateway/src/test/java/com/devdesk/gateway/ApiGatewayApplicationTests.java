package com.devdesk.gateway;

import com.devdesk.gateway.security.TokenStateClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;
import org.springframework.context.ApplicationContext;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "eureka.client.enabled=false"
})
class ApiGatewayApplicationTests {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private RouteDefinitionLocator routeDefinitionLocator;

    @MockitoBean
    private ReactiveJwtDecoder reactiveJwtDecoder;

    @MockitoBean
    private TokenStateClient tokenStateClient;

    @Test
    void contextLoadsWithExpectedServiceRoutesAndEnforcesEdgeSecurity() {
        List<RouteDefinition> routes = routeDefinitionLocator.getRouteDefinitions().collectList().block();
        assertThat(routes).isNotNull();
        assertThat(routes)
                .extracting(RouteDefinition::getId)
                .contains("document-service", "rag-service", "auth-service",
                        "ticket-service", "analytics-service", "notification-service");

        WebTestClient webTestClient = WebTestClient
                .bindToApplicationContext(context)
                .apply(SecurityMockServerConfigurers.springSecurity())
                .configureClient()
                .build();

        // Missing JWT on protected route returns 401
        webTestClient.get().uri("/api/documents")
                .exchange()
                .expectStatus().isUnauthorized();

        // Internal token-state endpoint must never be reachable through public Gateway
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Jwt validJwt = Jwt.withTokenValue("token-v1")
                .header("alg", "RS256")
                .subject(userId.toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("tenant_id", tenantId.toString())
                .claim("ver", 1L)
                .claim("roles", List.of("EMPLOYEE"))
                .claim("permissions", List.of("DOCUMENT_READ"))
                .build();
        when(reactiveJwtDecoder.decode("token-v1")).thenReturn(Mono.just(validJwt));
        when(tokenStateClient.fetchTokenState(userId))
                .thenReturn(Mono.just(new TokenStateClient.TokenState(userId, tenantId, true, true, 1L)));

        webTestClient.get().uri("/api/auth/internal/token-state/" + userId)
                .header("Authorization", "Bearer token-v1")
                .exchange()
                .expectStatus().isForbidden();

        // Superseded tokenVersion returns 401
        when(tokenStateClient.fetchTokenState(userId))
                .thenReturn(Mono.just(new TokenStateClient.TokenState(userId, tenantId, true, true, 2L)));

        webTestClient.get().uri("/api/documents")
                .header("Authorization", "Bearer token-v1")
                .exchange()
                .expectStatus().isUnauthorized();
    }
}
