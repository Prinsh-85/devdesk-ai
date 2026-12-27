package com.devdesk.auth.dto;

import java.time.Instant;

/**
 * Privacy-preserving SaaS platform metrics for {@code SUPER_ADMIN}.
 * Contains aggregate counts only and never exposes tenant employee PII, documents, or tickets.
 */
public record PlatformAnalyticsResponse(
        long totalCompanyTenants,
        long activeCompanyTenants,
        long suspendedCompanyTenants,
        long totalCompanyUsersCount,
        long totalPlatformOperators,
        Instant generatedAt
) {
}
