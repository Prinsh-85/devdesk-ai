package com.devdesk.gateway.security;

import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * Retrieves non-PII user tokenVersion and active-status metadata from auth-service.
 */
public interface TokenStateClient {

    record TokenState(UUID userId, UUID tenantId, boolean enabled, boolean tenantActive, long tokenVersion) {
    }

    Mono<TokenState> fetchTokenState(UUID userId);
}
