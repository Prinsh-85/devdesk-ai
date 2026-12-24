package com.devdesk.gateway.security;

import com.devdesk.gateway.config.GatewaySecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.UUID;

/**
 * Reactive HTTP client querying auth-service token-state endpoint so superseded or revoked
 * access tokens are rejected immediately at the edge.
 */
@Component
public class HttpTokenStateClient implements TokenStateClient {

    private static final Logger log = LoggerFactory.getLogger(HttpTokenStateClient.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final WebClient webClient;
    private final GatewaySecurityProperties properties;

    public HttpTokenStateClient(WebClient.Builder webClientBuilder, GatewaySecurityProperties properties) {
        this.webClient = webClientBuilder.build();
        this.properties = properties;
    }

    @Override
    public Mono<TokenState> fetchTokenState(UUID userId) {
        String baseUri = properties.getTokenStateBaseUri().replaceAll("/+$", "");
        return webClient.get()
                .uri(baseUri + "/{userId}", userId)
                .retrieve()
                .bodyToMono(TokenState.class)
                .timeout(TIMEOUT)
                .onErrorResume(ex -> {
                    log.warn("Failed to verify token state for userId='{}': {}", userId, ex.getMessage());
                    return Mono.empty();
                });
    }
}
