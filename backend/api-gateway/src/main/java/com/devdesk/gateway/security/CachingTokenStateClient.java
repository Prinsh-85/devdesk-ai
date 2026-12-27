package com.devdesk.gateway.security;

import com.devdesk.gateway.config.GatewaySecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

/**
 * Read-through Redis cache wrapping {@link HttpTokenStateClient} for sub-millisecond tokenVersion
 * validation at API Gateway, with graceful fallback to HTTP when Redis is unavailable.
 */
@Component
@Primary
public class CachingTokenStateClient implements TokenStateClient {

    public static final String KEY_PREFIX = "devdesk:token-state:";
    private static final Logger log = LoggerFactory.getLogger(CachingTokenStateClient.class);
    private static final JsonMapper JSON_MAPPER = JsonMapper.shared();

    private final HttpTokenStateClient delegate;
    private final ReactiveStringRedisTemplate redisTemplate;
    private final GatewaySecurityProperties properties;

    public CachingTokenStateClient(
            HttpTokenStateClient delegate,
            ReactiveStringRedisTemplate redisTemplate,
            GatewaySecurityProperties properties) {
        this.delegate = delegate;
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    @Override
    public Mono<TokenState> fetchTokenState(UUID userId) {
        if (!properties.isTokenStateCacheEnabled()) {
            return delegate.fetchTokenState(userId);
        }

        String key = KEY_PREFIX + userId;
        return redisTemplate.opsForValue().get(key)
                .flatMap(this::deserialize)
                .onErrorResume(ex -> {
                    log.warn("Redis token-state lookup failed for userId='{}'; falling back to auth-service", userId, ex);
                    return Mono.empty();
                })
                .switchIfEmpty(Mono.defer(() -> fetchAndCache(key, userId)));
    }

    @Override
    public Mono<TokenState> refreshTokenState(UUID userId) {
        if (!properties.isTokenStateCacheEnabled()) {
            return delegate.fetchTokenState(userId);
        }
        return fetchAndCache(KEY_PREFIX + userId, userId);
    }

    private Mono<TokenState> fetchAndCache(String key, UUID userId) {
        return delegate.fetchTokenState(userId)
                .flatMap(state -> cacheState(key, state).thenReturn(state));
    }

    private Mono<Void> cacheState(String key, TokenState state) {
        try {
            String json = JSON_MAPPER.writeValueAsString(state);
            return redisTemplate.opsForValue()
                    .set(key, json, properties.getTokenStateCacheTtl())
                    .onErrorResume(ex -> {
                        log.debug("Failed to cache token state in Redis for key='{}'", key, ex);
                        return Mono.just(false);
                    })
                    .then();
        } catch (RuntimeException ex) {
            return Mono.empty();
        }
    }

    private Mono<TokenState> deserialize(String rawJson) {
        try {
            return Mono.just(JSON_MAPPER.readValue(rawJson, TokenState.class));
        } catch (RuntimeException ex) {
            return Mono.empty();
        }
    }
}
