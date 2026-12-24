package com.devdesk.auth.security;

import com.devdesk.auth.config.AuthJwtProperties;
import com.devdesk.auth.entity.Permission;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Generates RS256 access tokens carrying tenant, user, role, permission, and tokenVersion claims.
 */
@Service
@RequiredArgsConstructor
public class JwtTokenService {

    public static final String CLAIM_EMAIL = "email";
    public static final String CLAIM_FULL_NAME = "full_name";
    public static final String CLAIM_TENANT_ID = "tenant_id";
    public static final String CLAIM_TENANT_SLUG = "tenant_slug";
    public static final String CLAIM_SCOPE_TYPE = "scope_type";
    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_PERMISSIONS = "permissions";
    public static final String CLAIM_TOKEN_VERSION = "ver";

    private final JwtEncoder jwtEncoder;
    private final AuthJwtProperties jwtProperties;

    /**
     * Mints an RS256 access token reflecting the user's currently active roles, permissions, and tokenVersion.
     */
    public String generateAccessToken(User user, Tenant tenant) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(jwtProperties.getAccessTokenTtl());

        List<String> activeRoles = user.getRoles().stream()
                .filter(Role::isActive)
                .map(Role::getName)
                .distinct()
                .sorted()
                .toList();

        List<String> activePermissions = user.getRoles().stream()
                .filter(Role::isActive)
                .flatMap(role -> role.getPermissions().stream())
                .map(Permission::getName)
                .distinct()
                .sorted()
                .toList();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtProperties.getIssuer())
                .subject(user.getId().toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(CLAIM_EMAIL, user.getEmail())
                .claim(CLAIM_FULL_NAME, user.getFullName())
                .claim(CLAIM_TENANT_ID, user.getTenantId().toString())
                .claim(CLAIM_TENANT_SLUG, tenant.getSlug())
                .claim(CLAIM_SCOPE_TYPE, tenant.isSystemPlatform() ? "PLATFORM" : "TENANT")
                .claim(CLAIM_ROLES, activeRoles)
                .claim(CLAIM_PERMISSIONS, activePermissions)
                .claim(CLAIM_TOKEN_VERSION, user.getTokenVersion())
                .build();

        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256)
                .keyId(jwtProperties.getKeyId())
                .build();

        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public long getAccessTokenTtlSeconds() {
        return jwtProperties.getAccessTokenTtl().toSeconds();
    }
}
