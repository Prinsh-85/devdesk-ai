package com.devdesk.auth.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Authenticated principal extracted strictly from a verified RS256 JWT.
 */
public record AuthenticatedPrincipal(
        UUID userId,
        UUID tenantId,
        String tenantSlug,
        String email,
        String scopeType,
        List<String> roles,
        List<String> permissions,
        long tokenVersion
) {

    public boolean isPlatformAdmin() {
        return "PLATFORM".equals(scopeType) && roles.contains("SUPER_ADMIN");
    }

    public boolean isTenantAdmin() {
        return roles.contains("ADMIN");
    }

    public static AuthenticatedPrincipal fromJwt(Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        UUID tenantId = UUID.fromString(jwt.getClaimAsString(JwtTokenService.CLAIM_TENANT_ID));
        String tenantSlug = jwt.getClaimAsString(JwtTokenService.CLAIM_TENANT_SLUG);
        String email = jwt.getClaimAsString(JwtTokenService.CLAIM_EMAIL);
        String scopeType = jwt.getClaimAsString(JwtTokenService.CLAIM_SCOPE_TYPE);
        List<String> roles = safeStringList(jwt.getClaimAsStringList(JwtTokenService.CLAIM_ROLES));
        List<String> permissions = safeStringList(jwt.getClaimAsStringList(JwtTokenService.CLAIM_PERMISSIONS));
        Number ver = jwt.getClaim(JwtTokenService.CLAIM_TOKEN_VERSION);
        long tokenVersion = (ver != null) ? ver.longValue() : -1L;

        return new AuthenticatedPrincipal(
                userId, tenantId, tenantSlug, email, scopeType, roles, permissions, tokenVersion);
    }

    public static Collection<GrantedAuthority> extractAuthorities(Jwt jwt) {
        Set<GrantedAuthority> authorities = new HashSet<>();
        for (String role : safeStringList(jwt.getClaimAsStringList(JwtTokenService.CLAIM_ROLES))) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        for (String permission : safeStringList(jwt.getClaimAsStringList(JwtTokenService.CLAIM_PERMISSIONS))) {
            authorities.add(new SimpleGrantedAuthority(permission));
        }
        return authorities;
    }

    public static AuthenticatedPrincipal fromAuthentication(JwtAuthenticationToken authentication) {
        return fromJwt(authentication.getToken());
    }

    private static List<String> safeStringList(List<String> values) {
        return values != null ? List.copyOf(values) : List.of();
    }
}
