package com.devdesk.auth.controller;

import com.devdesk.auth.dto.AssignUserRolesRequest;
import com.devdesk.auth.dto.CreateRoleRequest;
import com.devdesk.auth.dto.PermissionResponse;
import com.devdesk.auth.dto.RoleResponse;
import com.devdesk.auth.dto.UpdateRoleRequest;
import com.devdesk.auth.dto.UpdateUserStatusRequest;
import com.devdesk.auth.dto.UserSummaryResponse;
import com.devdesk.auth.security.AuthenticatedPrincipal;
import com.devdesk.auth.service.RbacManagementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Tenant-scoped ADMIN endpoints for dynamic role creation, permission mapping, and user role assignment.
 * Tenant identity is always derived from the verified JWT principal, never from request parameters or headers.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class RbacController {

    private final RbacManagementService rbacService;

    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public ResponseEntity<List<PermissionResponse>> listPermissions() {
        return ResponseEntity.ok(rbacService.listTenantPermissions());
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public ResponseEntity<List<RoleResponse>> listRoles(JwtAuthenticationToken authentication) {
        AuthenticatedPrincipal principal = AuthenticatedPrincipal.fromAuthentication(authentication);
        return ResponseEntity.ok(rbacService.listRoles(principal.tenantId()));
    }

    @PostMapping("/roles")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public ResponseEntity<RoleResponse> createRole(
            @Valid @RequestBody CreateRoleRequest request,
            JwtAuthenticationToken authentication) {
        AuthenticatedPrincipal principal = AuthenticatedPrincipal.fromAuthentication(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(rbacService.createRole(principal.tenantId(), request));
    }

    @PutMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public ResponseEntity<RoleResponse> updateRole(
            @PathVariable UUID roleId,
            @Valid @RequestBody UpdateRoleRequest request,
            JwtAuthenticationToken authentication) {
        AuthenticatedPrincipal principal = AuthenticatedPrincipal.fromAuthentication(authentication);
        return ResponseEntity.ok(rbacService.updateRole(principal.tenantId(), roleId, request));
    }

    @PatchMapping("/roles/{roleId}/deactivate")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public ResponseEntity<RoleResponse> deactivateRole(
            @PathVariable UUID roleId,
            JwtAuthenticationToken authentication) {
        AuthenticatedPrincipal principal = AuthenticatedPrincipal.fromAuthentication(authentication);
        return ResponseEntity.ok(rbacService.deactivateRole(principal.tenantId(), roleId));
    }

    @PatchMapping("/roles/{roleId}/activate")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public ResponseEntity<RoleResponse> activateRole(
            @PathVariable UUID roleId,
            JwtAuthenticationToken authentication) {
        AuthenticatedPrincipal principal = AuthenticatedPrincipal.fromAuthentication(authentication);
        return ResponseEntity.ok(rbacService.activateRole(principal.tenantId(), roleId));
    }

    @DeleteMapping("/roles/{roleId}")
    @PreAuthorize("hasRole('ADMIN') and hasAuthority('ROLE_MANAGE')")
    public ResponseEntity<Void> deleteDeactivatedRole(
            @PathVariable UUID roleId,
            JwtAuthenticationToken authentication) {
        AuthenticatedPrincipal principal = AuthenticatedPrincipal.fromAuthentication(authentication);
        rbacService.deleteDeactivatedRole(principal.tenantId(), roleId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ResponseEntity<List<UserSummaryResponse>> listUsers(JwtAuthenticationToken authentication) {
        AuthenticatedPrincipal principal = AuthenticatedPrincipal.fromAuthentication(authentication);
        return ResponseEntity.ok(rbacService.listUsers(principal.tenantId()));
    }

    @PutMapping("/users/{userId}/roles")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ResponseEntity<UserSummaryResponse> assignUserRoles(
            @PathVariable UUID userId,
            @Valid @RequestBody AssignUserRolesRequest request,
            JwtAuthenticationToken authentication) {
        AuthenticatedPrincipal principal = AuthenticatedPrincipal.fromAuthentication(authentication);
        return ResponseEntity.ok(rbacService.assignUserRoles(principal.tenantId(), userId, request));
    }

    @PatchMapping("/users/{userId}/status")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ResponseEntity<UserSummaryResponse> updateUserStatus(
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateUserStatusRequest request,
            JwtAuthenticationToken authentication) {
        AuthenticatedPrincipal principal = AuthenticatedPrincipal.fromAuthentication(authentication);
        return ResponseEntity.ok(rbacService.updateUserStatus(
                principal.tenantId(), userId, principal.userId(), request.enabled()));
    }
}
