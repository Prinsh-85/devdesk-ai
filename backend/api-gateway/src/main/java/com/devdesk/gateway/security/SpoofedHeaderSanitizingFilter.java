package com.devdesk.gateway.security;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * Strips any client-supplied tenant, user, role, permission, or token-version headers
 * so downstream microservices never accept spoofed identity context from external callers.
 */
@Component
public class SpoofedHeaderSanitizingFilter implements WebFilter, GlobalFilter, Ordered {

    public static final List<String> SENSITIVE_IDENTITY_HEADERS = List.of(
            "X-Tenant-Id",
            "X-Tenant-Slug",
            "X-User-Id",
            "X-User-Email",
            "X-User-Roles",
            "X-User-Permissions",
            "X-Roles",
            "X-Permissions",
            "X-Token-Version",
            "X-Auth-Scope"
    );

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return chain.filter(stripHeaders(exchange));
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return chain.filter(stripHeaders(exchange));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    private ServerWebExchange stripHeaders(ServerWebExchange exchange) {
        ServerHttpRequest sanitized = exchange.getRequest().mutate()
                .headers(headers -> SENSITIVE_IDENTITY_HEADERS.forEach(headers::remove))
                .build();
        return exchange.mutate().request(sanitized).build();
    }
}
