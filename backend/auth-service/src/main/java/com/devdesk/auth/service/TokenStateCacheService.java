package com.devdesk.auth.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Evicts cached gateway token-state entries in Redis when user roles, permissions,
 * user status, tenant status, or session versions change.
 * Fails gracefully if Redis is unavailable so core authentication operations never break.
 */
@Slf4j
@Service
public class TokenStateCacheService {

    static final String KEY_PREFIX = "devdesk:token-state:";

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;

    public TokenStateCacheService(ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.redisTemplateProvider = redisTemplateProvider;
    }

    public void evictUser(UUID userId) {
        if (userId == null) {
            return;
        }
        evictUsers(List.of(userId));
    }

    public void evictUsers(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            return;
        }
        List<String> keys = userIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .map(id -> KEY_PREFIX + id)
                .toList();
        if (keys.isEmpty()) {
            return;
        }
        try {
            redisTemplate.delete(keys);
            log.debug("Evicted {} cached token-state entries from Redis", keys.size());
        } catch (Exception ex) {
            log.warn("Failed to evict token-state keys from Redis (continuing safely): {}", ex.getMessage());
        }
    }
}
