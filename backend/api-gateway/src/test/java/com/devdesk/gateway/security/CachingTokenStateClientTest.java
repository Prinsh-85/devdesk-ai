package com.devdesk.gateway.security;

import com.devdesk.gateway.config.GatewaySecurityProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CachingTokenStateClientTest {

    @Mock
    private HttpTokenStateClient httpDelegate;

    @Mock
    private ReactiveStringRedisTemplate redisTemplate;

    @Mock
    private ReactiveValueOperations<String, String> valueOps;

    private GatewaySecurityProperties properties;
    private CachingTokenStateClient client;

    @BeforeEach
    void setUp() {
        properties = new GatewaySecurityProperties();
        properties.setTokenStateCacheEnabled(true);
        properties.setTokenStateCacheTtl(Duration.ofMinutes(5));
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        client = new CachingTokenStateClient(httpDelegate, redisTemplate, properties);
    }

    @Test
    void fetchTokenState_returnsCachedValueWithoutCallingHttpDelegate() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        String cachedJson = """
                {"userId":"%s","tenantId":"%s","enabled":true,"tenantActive":true,"tokenVersion":3}
                """.formatted(userId, tenantId).trim();

        when(valueOps.get(CachingTokenStateClient.KEY_PREFIX + userId)).thenReturn(Mono.just(cachedJson));

        StepVerifier.create(client.fetchTokenState(userId))
                .expectNext(new TokenStateClient.TokenState(userId, tenantId, true, true, 3L))
                .verifyComplete();

        verifyNoInteractions(httpDelegate);
    }

    @Test
    void fetchTokenState_queriesDelegateOnCacheMissAndStoresInRedis() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        String key = CachingTokenStateClient.KEY_PREFIX + userId;
        TokenStateClient.TokenState state = new TokenStateClient.TokenState(userId, tenantId, true, true, 1L);

        when(valueOps.get(key)).thenReturn(Mono.empty());
        when(httpDelegate.fetchTokenState(userId)).thenReturn(Mono.just(state));
        when(valueOps.set(eq(key), anyString(), eq(Duration.ofMinutes(5)))).thenReturn(Mono.just(true));

        StepVerifier.create(client.fetchTokenState(userId))
                .expectNext(state)
                .verifyComplete();

        verify(httpDelegate).fetchTokenState(userId);
        verify(valueOps).set(eq(key), anyString(), eq(Duration.ofMinutes(5)));
    }

    @Test
    void fetchTokenState_fallsBackToHttpDelegateWhenRedisErrors() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        TokenStateClient.TokenState state = new TokenStateClient.TokenState(userId, tenantId, true, true, 2L);

        when(valueOps.get(CachingTokenStateClient.KEY_PREFIX + userId))
                .thenReturn(Mono.error(new RuntimeException("Redis down")));
        when(httpDelegate.fetchTokenState(userId)).thenReturn(Mono.just(state));
        when(valueOps.set(anyString(), anyString(), eq(Duration.ofMinutes(5))))
                .thenReturn(Mono.error(new RuntimeException("Redis down")));

        StepVerifier.create(client.fetchTokenState(userId))
                .expectNext(state)
                .verifyComplete();
    }
}
