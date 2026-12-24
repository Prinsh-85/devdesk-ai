package com.devdesk.auth.controller;

import com.devdesk.auth.dto.AuthTokenResponse;
import com.devdesk.auth.dto.LoginRequest;
import com.devdesk.auth.dto.RefreshTokenRequest;
import com.devdesk.auth.dto.RegisterRequest;
import com.devdesk.auth.dto.TenantRegisterRequest;
import com.devdesk.auth.dto.UserSummaryResponse;
import com.devdesk.auth.security.AuthenticatedPrincipal;
import com.devdesk.auth.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication and tenant-onboarding endpoints.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/tenants/register")
    public ResponseEntity<AuthTokenResponse> registerTenant(
            @Valid @RequestBody TenantRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registerTenant(request));
    }

    @PostMapping("/register")
    public ResponseEntity<AuthTokenResponse> registerUser(
            @Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registerUser(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthTokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthTokenResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(JwtAuthenticationToken authentication) {
        authService.logoutAll(AuthenticatedPrincipal.fromAuthentication(authentication));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public ResponseEntity<UserSummaryResponse> me(JwtAuthenticationToken authentication) {
        return ResponseEntity.ok(authService.getCurrentUser(AuthenticatedPrincipal.fromAuthentication(authentication)));
    }
}
