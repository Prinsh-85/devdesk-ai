package com.devdesk.auth.security;

import com.devdesk.auth.dto.ErrorResponse;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.Optional;

/**
 * Enforces immediate access-token invalidation when a user's roles, permissions, account status,
 * or tenant status have changed since the JWT was minted.
 */
@Component
@RequiredArgsConstructor
public class TokenVersionValidationFilter extends OncePerRequestFilter {

    private static final JsonMapper JSON_MAPPER = JsonMapper.shared();

    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            AuthenticatedPrincipal principal;
            try {
                principal = AuthenticatedPrincipal.fromAuthentication(jwtAuth);
            } catch (RuntimeException ex) {
                rejectUnauthorized(request, response, "Malformed JWT identity claims");
                return;
            }

            Optional<User> userOpt = userRepository.findById(principal.userId());
            if (userOpt.isEmpty()) {
                rejectUnauthorized(request, response, "Token user no longer exists");
                return;
            }
            User user = userOpt.get();
            if (!user.isEnabled()
                    || !user.getTenantId().equals(principal.tenantId())
                    || user.getTokenVersion() != principal.tokenVersion()) {
                rejectUnauthorized(request, response, "Access token has been invalidated; please re-authenticate");
                return;
            }

            Optional<Tenant> tenantOpt = tenantRepository.findById(principal.tenantId());
            if (tenantOpt.isEmpty() || tenantOpt.get().getStatus() != TenantStatus.ACTIVE) {
                rejectUnauthorized(request, response, "Tenant account is not active");
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private void rejectUnauthorized(
            HttpServletRequest request,
            HttpServletResponse response,
            String message) throws IOException {
        SecurityContextHolder.clearContext();
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ErrorResponse error = new ErrorResponse(
                Instant.now(),
                HttpStatus.UNAUTHORIZED.value(),
                HttpStatus.UNAUTHORIZED.getReasonPhrase(),
                message,
                request.getRequestURI()
        );
        response.getWriter().write(JSON_MAPPER.writeValueAsString(error));
    }
}
