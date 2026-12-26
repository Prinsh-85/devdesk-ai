package com.devdesk.ticket.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Verified tenant and user identity extracted strictly from an RS256 JWT.
 * Never trusts client-supplied tenant, user, or role headers.
 */
public record TenantContext(
        UUID userId,
        UUID tenantId,
        String tenantSlug,
        String email,
        String scopeType,
        Set<String> roles,
        Set<String> permissions,
        long tokenVersion
) {

    public static final String CLAIM_TENANT_ID = "tenant_id";
    public static final String CLAIM_TENANT_SLUG = "tenant_slug";
    public static final String CLAIM_EMAIL = "email";
    public static final String CLAIM_SCOPE_TYPE = "scope_type";
    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_PERMISSIONS = "permissions";
    public static final String CLAIM_TOKEN_VERSION = "ver";

    public boolean hasPermission(String permission) {
        return permission != null && permissions.contains(permission.trim().toUpperCase(Locale.ROOT));
    }

    public boolean isTenantAdmin() {
        return roles.contains("ADMIN");
    }

    public static TenantContext fromAuthentication(Authentication authentication) {
        Authentication effective = authentication != null
                ? authentication
                : SecurityContextHolder.getContext().getAuthentication();

        if (!(effective instanceof JwtAuthenticationToken jwtAuth)) {
            throw new AuthenticationCredentialsNotFoundException("Authenticated JWT principal is required");
        }
        return fromJwt(jwtAuth.getToken());
    }

    public static TenantContext fromJwt(Jwt jwt) {
        if (jwt == null || !StringUtils.hasText(jwt.getSubject())) {
            throw new AccessDeniedException("Missing subject claim in JWT");
        }
        String rawTenantId = jwt.getClaimAsString(CLAIM_TENANT_ID);
        if (!StringUtils.hasText(rawTenantId)) {
            throw new AccessDeniedException("Missing tenant_id claim in JWT");
        }

        UUID userId;
        UUID tenantId;
        try {
            userId = UUID.fromString(jwt.getSubject());
            tenantId = UUID.fromString(rawTenantId);
        } catch (IllegalArgumentException ex) {
            throw new AccessDeniedException("Malformed identity UUID claims in JWT", ex);
        }

        String tenantSlug = jwt.getClaimAsString(CLAIM_TENANT_SLUG);
        String email = jwt.getClaimAsString(CLAIM_EMAIL);
        String scopeType = jwt.getClaimAsString(CLAIM_SCOPE_TYPE);
        Set<String> roles = normalizeSet(jwt.getClaimAsStringList(CLAIM_ROLES));
        Set<String> permissions = normalizeSet(jwt.getClaimAsStringList(CLAIM_PERMISSIONS));
        Number ver = jwt.getClaim(CLAIM_TOKEN_VERSION);
        long tokenVersion = (ver != null) ? ver.longValue() : -1L;

        return new TenantContext(userId, tenantId, tenantSlug, email, scopeType, roles, permissions, tokenVersion);
    }

    public static Collection<GrantedAuthority> extractAuthorities(Jwt jwt) {
        Set<GrantedAuthority> authorities = new HashSet<>();
        for (String role : normalizeSet(jwt.getClaimAsStringList(CLAIM_ROLES))) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        for (String permission : normalizeSet(jwt.getClaimAsStringList(CLAIM_PERMISSIONS))) {
            authorities.add(new SimpleGrantedAuthority(permission));
        }
        return authorities;
    }

    private static Set<String> normalizeSet(List<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }
        Set<String> normalized = new HashSet<>();
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                normalized.add(value.trim().toUpperCase(Locale.ROOT));
            }
        }
        return Set.copyOf(normalized);
    }
}
