package com.devdesk.auth.security;

import com.devdesk.auth.config.AuthJwtProperties;
import com.devdesk.auth.config.RsaKeyConfig;
import com.devdesk.auth.entity.Permission;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.RoleScope;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.entity.User;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JwtTokenServiceTest {

    @Test
    void generateAccessToken_signsRs256WithTenantRolesPermissionsAndTokenVersion() {
        AuthJwtProperties props = new AuthJwtProperties();
        RsaKeyConfig keyConfig = new RsaKeyConfig();
        RSAKey rsaKey = keyConfig.rsaSigningKey(props);
        JwtEncoder encoder = keyConfig.jwtEncoder(rsaKey);
        JwtDecoder decoder = keyConfig.jwtDecoder(rsaKey);
        JwtTokenService tokenService = new JwtTokenService(encoder, props);

        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .id(tenantId)
                .name("Acme Corp")
                .slug("acme")
                .status(TenantStatus.ACTIVE)
                .systemPlatform(false)
                .build();

        Permission readDoc = Permission.builder().name("DOCUMENT_READ").scope(RoleScope.TENANT).build();
        Permission chat = Permission.builder().name("RAG_CHAT").scope(RoleScope.TENANT).build();
        Permission hiddenPerm = Permission.builder().name("USER_MANAGE").scope(RoleScope.TENANT).build();

        Role activeRole = Role.builder()
                .tenantId(tenantId)
                .name("EMPLOYEE")
                .active(true)
                .permissions(Set.of(readDoc, chat))
                .build();
        Role inactiveRole = Role.builder()
                .tenantId(tenantId)
                .name("OLD_ADMIN")
                .active(false)
                .permissions(Set.of(hiddenPerm))
                .build();

        User user = User.builder()
                .id(userId)
                .tenantId(tenantId)
                .fullName("Jane Doe")
                .email("jane@acme.com")
                .tokenVersion(3L)
                .roles(Set.of(activeRole, inactiveRole))
                .build();

        String token = tokenService.generateAccessToken(user, tenant);
        Jwt decoded = decoder.decode(token);

        assertThat(decoded.getHeaders().get("alg")).isEqualTo("RS256");
        assertThat(decoded.getSubject()).isEqualTo(userId.toString());
        assertThat(decoded.getClaimAsString(JwtTokenService.CLAIM_TENANT_ID)).isEqualTo(tenantId.toString());
        assertThat(decoded.getClaimAsString(JwtTokenService.CLAIM_TENANT_SLUG)).isEqualTo("acme");
        assertThat(decoded.getClaimAsStringList(JwtTokenService.CLAIM_ROLES)).containsExactly("EMPLOYEE");
        assertThat(decoded.getClaimAsStringList(JwtTokenService.CLAIM_PERMISSIONS))
                .containsExactly("DOCUMENT_READ", "RAG_CHAT");
        Number ver = decoded.getClaim(JwtTokenService.CLAIM_TOKEN_VERSION);
        assertThat(ver.longValue()).isEqualTo(3L);
    }
}
