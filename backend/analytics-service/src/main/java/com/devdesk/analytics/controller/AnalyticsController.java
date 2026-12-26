package com.devdesk.analytics.controller;

import com.devdesk.analytics.dto.AnalyticsOverviewResponse;
import com.devdesk.analytics.dto.TicketBreakdownResponse;
import com.devdesk.analytics.security.TenantContext;
import com.devdesk.analytics.service.AnalyticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for tenant-scoped analytics dashboards.
 */
@RestController
@RequestMapping("/api/analytics")
@PreAuthorize("hasAuthority('ANALYTICS_READ')")
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    @GetMapping("/overview")
    public ResponseEntity<AnalyticsOverviewResponse> getOverview(Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(analyticsService.getOverview(context));
    }

    @GetMapping("/tickets/breakdown")
    public ResponseEntity<TicketBreakdownResponse> getTicketBreakdown(Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(analyticsService.getTicketBreakdown(context));
    }
}
