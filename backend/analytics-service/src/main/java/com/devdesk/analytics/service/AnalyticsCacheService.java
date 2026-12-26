package com.devdesk.analytics.service;

import com.devdesk.analytics.dto.AnalyticsOverviewResponse;
import com.devdesk.analytics.dto.TicketBreakdownResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped Redis read-through cache for analytics KPI responses.
 * Keys are isolated by tenantId and evicted whenever Kafka ticket or document events arrive.
 * Fails gracefully on Redis errors so dashboard reads fall back to PostgreSQL.
 */
@Slf4j
@Service
public class AnalyticsCacheService {

    static final String OVERVIEW_KEY_PREFIX = "devdesk:analytics:overview:";
    static final String BREAKDOWN_KEY_PREFIX = "devdesk:analytics:breakdown:";

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final boolean enabled;
    private final Duration ttl;
    private final JsonMapper jsonMapper;

    public AnalyticsCacheService(
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            @Value("${analytics.cache.enabled:true}") boolean enabled,
            @Value("${analytics.cache.ttl:5m}") Duration ttl) {
        this.redisTemplateProvider = redisTemplateProvider;
        this.enabled = enabled;
        this.ttl = ttl != null && !ttl.isNegative() && !ttl.isZero() ? ttl : Duration.ofMinutes(5);
        this.jsonMapper = JsonMapper.builder().findAndAddModules().build();
    }

    public Optional<AnalyticsOverviewResponse> getOverview(UUID tenantId) {
        return tenantId == null ? Optional.empty() : read(OVERVIEW_KEY_PREFIX + tenantId, AnalyticsOverviewResponse.class);
    }

    public void putOverview(UUID tenantId, AnalyticsOverviewResponse response) {
        if (tenantId != null && response != null) {
            write(OVERVIEW_KEY_PREFIX + tenantId, response);
        }
    }

    public Optional<TicketBreakdownResponse> getBreakdown(UUID tenantId) {
        return tenantId == null ? Optional.empty() : read(BREAKDOWN_KEY_PREFIX + tenantId, TicketBreakdownResponse.class);
    }

    public void putBreakdown(UUID tenantId, TicketBreakdownResponse response) {
        if (tenantId != null && response != null) {
            write(BREAKDOWN_KEY_PREFIX + tenantId, response);
        }
    }

    public void evictTenant(UUID tenantId) {
        if (!enabled || tenantId == null) {
            return;
        }
        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.delete(List.of(OVERVIEW_KEY_PREFIX + tenantId, BREAKDOWN_KEY_PREFIX + tenantId));
            log.debug("Evicted analytics Redis cache for tenantId='{}'", tenantId);
        } catch (Exception ex) {
            log.warn("Failed to evict analytics cache for tenantId='{}': {}", tenantId, ex.getMessage());
        }
    }

    private <T> Optional<T> read(String key, Class<T> type) {
        if (!enabled) {
            return Optional.empty();
        }
        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            return Optional.empty();
        }
        try {
            String raw = redisTemplate.opsForValue().get(key);
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(jsonMapper.readValue(raw, type));
        } catch (Exception ex) {
            log.warn("Analytics Redis read failed for key='{}', falling back to database: {}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    private void write(String key, Object value) {
        if (!enabled) {
            return;
        }
        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            return;
        }
        try {
            String payload = jsonMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(key, payload, ttl);
        } catch (Exception ex) {
            log.warn("Analytics Redis write failed for key='{}': {}", key, ex.getMessage());
        }
    }
}
