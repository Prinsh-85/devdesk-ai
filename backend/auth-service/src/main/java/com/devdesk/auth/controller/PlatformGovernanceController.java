package com.devdesk.auth.controller;

import com.devdesk.auth.dto.CreatePlatformAdminRequest;
import com.devdesk.auth.dto.PlatformAnalyticsResponse;
import com.devdesk.auth.dto.PlatformSettingsResponse;
import com.devdesk.auth.dto.UpdateUserStatusRequest;
import com.devdesk.auth.dto.UserSummaryResponse;
import com.devdesk.auth.security.AuthenticatedPrincipal;
import com.devdesk.auth.service.PlatformTenantService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Privacy-preserving platform governance endpoints restricted strictly to {@code SUPER_ADMIN}.
 * Exposes aggregate SaaS metrics, non-secret security settings, and internal platform operators only.
 */
@RestController
@RequestMapping("/api/platform")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@RequiredArgsConstructor
public class PlatformGovernanceController {

    private final PlatformTenantService platformTenantService;

    @GetMapping("/analytics")
    @PreAuthorize("hasAuthority('PLATFORM_ANALYTICS_READ')")
    public ResponseEntity<PlatformAnalyticsResponse> getPlatformAnalytics() {
        return ResponseEntity.ok(platformTenantService.getPlatformAnalytics());
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('PLATFORM_SETTINGS_MANAGE')")
    public ResponseEntity<PlatformSettingsResponse> getPlatformSettings() {
        return ResponseEntity.ok(platformTenantService.getPlatformSettings());
    }

    @GetMapping("/admins")
    @PreAuthorize("hasAuthority('PLATFORM_ADMIN_MANAGE')")
    public ResponseEntity<List<UserSummaryResponse>> listPlatformAdmins() {
        return ResponseEntity.ok(platformTenantService.listPlatformAdmins());
    }

    @PostMapping("/admins")
    @PreAuthorize("hasAuthority('PLATFORM_ADMIN_MANAGE')")
    public ResponseEntity<UserSummaryResponse> createPlatformAdmin(
            @Valid @RequestBody CreatePlatformAdminRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(platformTenantService.createPlatformAdmin(request));
    }

    @PatchMapping("/admins/{userId}/status")
    @PreAuthorize("hasAuthority('PLATFORM_ADMIN_MANAGE')")
    public ResponseEntity<UserSummaryResponse> updatePlatformAdminStatus(
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateUserStatusRequest request,
            JwtAuthenticationToken authentication) {
        AuthenticatedPrincipal principal = AuthenticatedPrincipal.fromAuthentication(authentication);
        return ResponseEntity.ok(
                platformTenantService.updatePlatformAdminStatus(userId, principal.userId(), request.enabled()));
    }
}
