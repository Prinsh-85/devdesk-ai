package com.devdesk.auth.security;

import com.devdesk.auth.entity.Permission;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.RoleScope;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.repository.PermissionRepository;
import com.devdesk.auth.repository.RefreshTokenRepository;
import com.devdesk.auth.repository.RoleRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "eureka.client.enabled=false",
        "auth.bootstrap.seed-enabled=false"
})
@AutoConfigureMockMvc
class AuthSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenService jwtTokenService;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private RSAKey rsaSigningKey;

    @MockitoBean
    private TenantRepository tenantRepository;

    @MockitoBean
    private PermissionRepository permissionRepository;

    @MockitoBean
    private RoleRepository roleRepository;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private RefreshTokenRepository refreshTokenRepository;

    private UUID tenantId;
    private Tenant activeTenant;
    private User adminUser;
    private User employeeUser;

    @BeforeEach
    void setUp() {
        tenantId = UUID.randomUUID();
        activeTenant = Tenant.builder()
                .id(tenantId)
                .name("Acme Corp")
                .slug("acme")
                .status(TenantStatus.ACTIVE)
                .systemPlatform(false)
                .build();

        Permission roleManage = Permission.builder().name("ROLE_MANAGE").scope(RoleScope.TENANT).build();
        Permission ragChat = Permission.builder().name("RAG_CHAT").scope(RoleScope.TENANT).build();

        Role adminRole = Role.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .name("ADMIN")
                .scope(RoleScope.TENANT)
                .active(true)
                .systemProtected(true)
                .permissions(Set.of(roleManage, ragChat))
                .build();
        Role empRole = Role.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .name("EMPLOYEE")
                .scope(RoleScope.TENANT)
                .active(true)
                .permissions(Set.of(ragChat))
                .build();

        adminUser = User.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .fullName("Alice Admin")
                .email("admin@acme.com")
                .passwordHash("hash")
                .enabled(true)
                .tokenVersion(1L)
                .roles(Set.of(adminRole))
                .build();

        employeeUser = User.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .fullName("Bob Emp")
                .email("bob@acme.com")
                .passwordHash("hash")
                .enabled(true)
                .tokenVersion(1L)
                .roles(Set.of(empRole))
                .build();

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(activeTenant));
        when(userRepository.findById(adminUser.getId())).thenReturn(Optional.of(adminUser));
        when(userRepository.findById(employeeUser.getId())).thenReturn(Optional.of(employeeUser));
        when(userRepository.findByIdAndTenantId(adminUser.getId(), tenantId)).thenReturn(Optional.of(adminUser));
        when(roleRepository.findByTenantIdOrderByNameAsc(tenantId)).thenReturn(List.of(adminRole, empRole));
    }

    @Test
    void jwksEndpoint_exposesPublicRsaKeyWithoutAuth() throws Exception {
        mockMvc.perform(get("/api/auth/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].kid").value(rsaSigningKey.getKeyID()));
    }

    @Test
    void protectedEndpoints_rejectMissingExpiredAndTamperedTokens() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        String validToken = jwtTokenService.generateAccessToken(adminUser, activeTenant);
        String tamperedToken = validToken.substring(0, validToken.length() - 4) + "AAAA";
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + tamperedToken))
                .andExpect(status().isUnauthorized());

        String expiredToken = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).keyId(rsaSigningKey.getKeyID()).build(),
                JwtClaimsSet.builder()
                        .issuer("devdesk-ai-auth")
                        .subject(adminUser.getId().toString())
                        .issuedAt(Instant.now().minusSeconds(3600))
                        .expiresAt(Instant.now().minusSeconds(60))
                        .claim(JwtTokenService.CLAIM_TENANT_ID, tenantId.toString())
                        .claim(JwtTokenService.CLAIM_TOKEN_VERSION, 1L)
                        .build()
        )).getTokenValue();

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenVersionFilter_rejectsSupersededAccessTokenImmediately() throws Exception {
        String tokenIssuedAtV1 = jwtTokenService.generateAccessToken(adminUser, activeTenant);
        adminUser.setTokenVersion(2L);

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + tokenIssuedAtV1))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Access token has been invalidated; please re-authenticate"));
    }

    @Test
    void rbac_enforcesPermissionsAndIgnoresClientSpoofedHeaders() throws Exception {
        String empToken = jwtTokenService.generateAccessToken(employeeUser, activeTenant);
        String adminToken = jwtTokenService.generateAccessToken(adminUser, activeTenant);

        mockMvc.perform(get("/api/auth/roles")
                        .header("Authorization", "Bearer " + empToken)
                        .header("X-User-Roles", "ADMIN,SUPER_ADMIN")
                        .header("X-User-Permissions", "ROLE_MANAGE,TENANT_MANAGE"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/platform/tenants")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-User-Roles", "SUPER_ADMIN"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/auth/roles")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("ADMIN"));

        mockMvc.perform(post("/api/auth/roles")
                        .header("Authorization", "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"HACKER\",\"permissionNames\":[\"RAG_CHAT\"]}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/platform/analytics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void superAdmin_canAccessPlatformGovernance_butCannotAccessCompanyEmployeeEndpoints() throws Exception {
        UUID platformTenantId = UUID.randomUUID();
        Tenant platformTenant = Tenant.builder()
                .id(platformTenantId)
                .name("DevDesk Platform")
                .slug("platform")
                .status(TenantStatus.ACTIVE)
                .systemPlatform(true)
                .build();

        Permission tenantManage = Permission.builder().name("TENANT_MANAGE").scope(RoleScope.PLATFORM).build();
        Permission analyticsRead = Permission.builder().name("PLATFORM_ANALYTICS_READ").scope(RoleScope.PLATFORM).build();
        Permission adminManage = Permission.builder().name("PLATFORM_ADMIN_MANAGE").scope(RoleScope.PLATFORM).build();
        Permission settingsManage = Permission.builder().name("PLATFORM_SETTINGS_MANAGE").scope(RoleScope.PLATFORM).build();

        Role superAdminRole = Role.builder()
                .id(UUID.randomUUID())
                .name("SUPER_ADMIN")
                .scope(RoleScope.PLATFORM)
                .active(true)
                .systemProtected(true)
                .permissions(Set.of(tenantManage, analyticsRead, adminManage, settingsManage))
                .build();

        User superAdmin = User.builder()
                .id(UUID.randomUUID())
                .tenantId(platformTenantId)
                .fullName("Platform Owner")
                .email("superadmin@devdesk.ai")
                .passwordHash("hash")
                .enabled(true)
                .tokenVersion(1L)
                .roles(Set.of(superAdminRole))
                .build();

        when(tenantRepository.findById(platformTenantId)).thenReturn(Optional.of(platformTenant));
        when(tenantRepository.findFirstBySystemPlatformTrue()).thenReturn(Optional.of(platformTenant));
        when(userRepository.findById(superAdmin.getId())).thenReturn(Optional.of(superAdmin));
        when(userRepository.findByTenantIdOrderByCreatedAtDesc(platformTenantId)).thenReturn(List.of(superAdmin));

        String superToken = jwtTokenService.generateAccessToken(superAdmin, platformTenant);

        mockMvc.perform(get("/api/platform/analytics")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/platform/settings")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.platformTenantSlug").value("platform"));

        mockMvc.perform(get("/api/platform/admins")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].email").value("superadmin@devdesk.ai"));

        // Privacy guarantee: SUPER_ADMIN cannot read company users or company roles
        mockMvc.perform(get("/api/auth/users")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/auth/roles")
                        .header("Authorization", "Bearer " + superToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteDeactivatedRole_restrictedStrictlyToAdminRole() throws Exception {
        UUID customRoleId = UUID.randomUUID();
        Role roleManagerRole = Role.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .name("CUSTOM_ROLE_MANAGER")
                .scope(RoleScope.TENANT)
                .active(true)
                .permissions(Set.of(Permission.builder().name("ROLE_MANAGE").scope(RoleScope.TENANT).build()))
                .build();
        User customManager = User.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .fullName("Custom Role Mgr")
                .email("custom@acme.com")
                .passwordHash("hash")
                .enabled(true)
                .tokenVersion(1L)
                .roles(Set.of(roleManagerRole))
                .build();
        Role inactiveRole = Role.builder()
                .id(customRoleId)
                .tenantId(tenantId)
                .name("HR_MANAGAR")
                .scope(RoleScope.TENANT)
                .active(false)
                .systemProtected(false)
                .build();

        when(userRepository.findById(customManager.getId())).thenReturn(Optional.of(customManager));
        when(roleRepository.findByIdAndTenantId(customRoleId, tenantId)).thenReturn(Optional.of(inactiveRole));
        when(userRepository.countEnabledUsersWithOnlyActiveRole(tenantId, customRoleId)).thenReturn(0L);
        when(userRepository.findByTenantIdAndRoles_Id(tenantId, customRoleId)).thenReturn(List.of());

        String customMgrToken = jwtTokenService.generateAccessToken(customManager, activeTenant);
        mockMvc.perform(delete("/api/auth/roles/" + customRoleId)
                        .header("Authorization", "Bearer " + customMgrToken))
                .andExpect(status().isForbidden());

        String adminToken = jwtTokenService.generateAccessToken(adminUser, activeTenant);
        mockMvc.perform(delete("/api/auth/roles/" + customRoleId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
    }
}
