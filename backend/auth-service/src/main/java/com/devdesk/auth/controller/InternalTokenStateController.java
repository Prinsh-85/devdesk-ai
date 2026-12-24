package com.devdesk.auth.controller;

import com.devdesk.auth.dto.TokenStateResponse;
import com.devdesk.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Exposes non-PII user tokenVersion and active-status metadata so API Gateway and downstream
 * services can enforce immediate access-token invalidation after role/permission/tenant changes.
 */
@RestController
@RequestMapping("/api/auth/internal/token-state")
@RequiredArgsConstructor
public class InternalTokenStateController {

    private final AuthService authService;

    @GetMapping("/{userId}")
    public ResponseEntity<TokenStateResponse> getTokenState(@PathVariable UUID userId) {
        return ResponseEntity.ok(authService.getTokenState(userId));
    }
}
