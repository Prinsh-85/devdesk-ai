package com.devdesk.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

/**
 * Configures distributed Redis rate limiting keys (tenant-scoped when authenticated, IP-scoped otherwise).
 */
@Configuration
public class GatewayRedisConfig {

    @Bean
    public KeyResolver tenantOrIpKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .mapNotNull(auth -> auth.getToken().getClaimAsString("tenant_id"))
                .filter(StringUtils::hasText)
                .map(tenantId -> "tenant:" + tenantId)
                .switchIfEmpty(Mono.fromSupplier(() -> {
                    InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
                    String ip = (remote != null && remote.getAddress() != null)
                            ? remote.getAddress().getHostAddress()
                            : "unknown";
                    return "ip:" + ip;
                }));
    }
}
