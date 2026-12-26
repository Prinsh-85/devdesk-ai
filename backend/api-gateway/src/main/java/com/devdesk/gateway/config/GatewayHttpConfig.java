package com.devdesk.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Provides reactive WebClient configuration separately from security filters to prevent
 * circular dependencies between WebClient consumers and SecurityWebFilterChain.
 */
@Configuration
public class GatewayHttpConfig {

    @Bean
    public WebClient.Builder webClientBuilder() {
        return WebClient.builder();
    }
}
