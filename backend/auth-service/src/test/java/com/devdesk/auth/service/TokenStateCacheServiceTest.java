package com.devdesk.auth.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TokenStateCacheServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void evictUsers_deletesPrefixedKeysAndIgnoresRedisErrors() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redisTemplate);

        TokenStateCacheService service = new TokenStateCacheService(provider);
        UUID userId = UUID.randomUUID();
        service.evictUser(userId);

        verify(redisTemplate).delete(List.of(TokenStateCacheService.KEY_PREFIX + userId));

        when(redisTemplate.delete(anyCollection())).thenThrow(new RuntimeException("Redis down"));
        assertThatCode(() -> service.evictUser(userId)).doesNotThrowAnyException();
    }

    @Test
    @SuppressWarnings("unchecked")
    void evictUsers_defersDeletionUntilAfterCommitWhenSynchronizationActive() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redisTemplate);

        TokenStateCacheService service = new TokenStateCacheService(provider);
        UUID userId = UUID.randomUUID();

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.evictUser(userId);
            verify(redisTemplate, never()).delete(anyCollection());

            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(redisTemplate).delete(List.of(TokenStateCacheService.KEY_PREFIX + userId));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
