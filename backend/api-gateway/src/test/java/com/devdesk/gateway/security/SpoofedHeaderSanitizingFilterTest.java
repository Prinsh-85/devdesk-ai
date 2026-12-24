package com.devdesk.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SpoofedHeaderSanitizingFilterTest {

    @Test
    void filter_stripsClientSuppliedIdentityAndRoleHeaders() {
        SpoofedHeaderSanitizingFilter filter = new SpoofedHeaderSanitizingFilter();

        MockServerHttpRequest request = MockServerHttpRequest.get("/api/documents")
                .header("Authorization", "Bearer valid.jwt.token")
                .header("X-Tenant-Id", "spoofed-tenant")
                .header("X-User-Id", "spoofed-user")
                .header("X-User-Roles", "SUPER_ADMIN,ADMIN")
                .header("X-User-Permissions", "TENANT_MANAGE")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();
        WebFilterChain chain = ex -> {
            captured.set(ex);
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();

        var sanitizedHeaders = captured.get().getRequest().getHeaders();
        assertThat(sanitizedHeaders.getFirst("Authorization")).isEqualTo("Bearer valid.jwt.token");
        SpoofedHeaderSanitizingFilter.SENSITIVE_IDENTITY_HEADERS
                .forEach(header -> assertThat(sanitizedHeaders.containsHeader(header)).isFalse());
    }
}
