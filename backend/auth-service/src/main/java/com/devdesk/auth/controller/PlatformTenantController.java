package com.devdesk.auth.controller;

import com.devdesk.auth.dto.TenantRegisterRequest;
import com.devdesk.auth.dto.TenantResponse;
import com.devdesk.auth.dto.UpdateTenantStatusRequest;
import com.devdesk.auth.service.PlatformTenantService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
 * Platform-wide tenant governance endpoints restricted strictly to {@code SUPER_ADMIN}.
 */
@RestController
@RequestMapping("/api/platform/tenants")
@PreAuthorize("hasRole('SUPER_ADMIN') and hasAuthority('TENANT_MANAGE')")
@RequiredArgsConstructor
public class PlatformTenantController {

    private final PlatformTenantService platformTenantService;

    @GetMapping
    public ResponseEntity<List<TenantResponse>> listTenants() {
        return ResponseEntity.ok(platformTenantService.listTenants());
    }

    @PostMapping
    public ResponseEntity<TenantResponse> createTenant(@Valid @RequestBody TenantRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(platformTenantService.createTenant(request));
    }

    @PatchMapping("/{tenantId}/status")
    public ResponseEntity<TenantResponse> updateTenantStatus(
            @PathVariable UUID tenantId,
            @Valid @RequestBody UpdateTenantStatusRequest request) {
        return ResponseEntity.ok(platformTenantService.updateTenantStatus(tenantId, request.status()));
    }
}
