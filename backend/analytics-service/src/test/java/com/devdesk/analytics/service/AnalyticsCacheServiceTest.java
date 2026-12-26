package com.devdesk.analytics.service;

import com.devdesk.analytics.dto.AnalyticsOverviewResponse;
import com.devdesk.analytics.dto.TicketBreakdownResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalyticsCacheServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void cachesAndEvictsOverviewAndBreakdownGracefully() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);

        AnalyticsCacheService cacheService = new AnalyticsCacheService(provider, true, Duration.ofMinutes(5));
        UUID tenantId = UUID.randomUUID();
        AnalyticsOverviewResponse overview = new AnalyticsOverviewResponse(
                tenantId, 3, 1, 1, 1, 0, 1, 2.0,
                Map.of("OPEN", 1L), Map.of("HIGH", 2L), Map.of("IT", 3L),
                2, 512L, Instant.parse("2026-12-26T10:00:00Z"));
        TicketBreakdownResponse breakdown = new TicketBreakdownResponse(
                tenantId, 3, Map.of("OPEN", 1L), Map.of("HIGH", 2L), Map.of("IT", 3L));

        cacheService.putOverview(tenantId, overview);
        cacheService.putBreakdown(tenantId, breakdown);

        verify(valueOps).set(eq(AnalyticsCacheService.OVERVIEW_KEY_PREFIX + tenantId), anyString(), eq(Duration.ofMinutes(5)));
        verify(valueOps).set(eq(AnalyticsCacheService.BREAKDOWN_KEY_PREFIX + tenantId), anyString(), eq(Duration.ofMinutes(5)));

        String serializedOverview = """
                {"tenantId":"%s","totalTickets":3,"openTickets":1,"inProgressTickets":1,"resolvedTickets":1,"closedTickets":0,"unassignedTickets":1,"averageResolutionHours":2.0,"ticketsByStatus":{"OPEN":1},"ticketsByPriority":{"HIGH":2},"ticketsByCategory":{"IT":3},"activeDocuments":2,"totalDocumentStorageBytes":512,"generatedAt":"2026-12-26T10:00:00Z"}
                """.formatted(tenantId).trim();
        when(valueOps.get(AnalyticsCacheService.OVERVIEW_KEY_PREFIX + tenantId)).thenReturn(serializedOverview);

        assertThat(cacheService.getOverview(tenantId)).contains(overview);

        cacheService.evictTenant(tenantId);
        verify(redisTemplate).delete(List.of(
                AnalyticsCacheService.OVERVIEW_KEY_PREFIX + tenantId,
                AnalyticsCacheService.BREAKDOWN_KEY_PREFIX + tenantId));

        when(valueOps.get(anyString())).thenThrow(new RuntimeException("Redis down"));
        when(redisTemplate.delete(anyCollection())).thenThrow(new RuntimeException("Redis down"));
        assertThat(cacheService.getOverview(tenantId)).isEmpty();
        assertThatCode(() -> cacheService.evictTenant(tenantId)).doesNotThrowAnyException();
    }
}
