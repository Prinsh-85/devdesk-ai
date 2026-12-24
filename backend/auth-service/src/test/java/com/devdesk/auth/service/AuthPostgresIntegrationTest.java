package com.devdesk.auth.service;

import com.devdesk.auth.dto.AssignUserRolesRequest;
import com.devdesk.auth.dto.AuthTokenResponse;
import com.devdesk.auth.dto.CreateRoleRequest;
import com.devdesk.auth.dto.LoginRequest;
import com.devdesk.auth.dto.RefreshTokenRequest;
import com.devdesk.auth.dto.RegisterRequest;
import com.devdesk.auth.dto.RoleResponse;
import com.devdesk.auth.dto.TenantRegisterRequest;
import com.devdesk.auth.repository.PermissionRepository;
import com.devdesk.auth.repository.RoleRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Real PostgreSQL integration test against devdesk_db (auth_schema) verifying idempotent seeding,
 * tenant registration, BCrypt login, refresh rotation & reuse revocation, and dynamic RBAC persistence.
 */
@Tag("integration")
@EnabledIfEnvironmentVariable(named = "RUN_PGVECTOR_IT", matches = "true")
@SpringBootTest(properties = {
        "eureka.client.enabled=false"
})
class AuthPostgresIntegrationTest {

    static {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
    }

    @Autowired
    private AuthDataSeeder authDataSeeder;

    @Autowired
    private AuthService authService;

    @Autowired
    private RbacManagementService rbacManagementService;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private PermissionRepository permissionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void seederIsIdempotentAndFullTenantRbacLifecycleWorksAgainstPostgres() {
        long permsBefore = permissionRepository.count();
        long tenantsBefore = tenantRepository.count();
        authDataSeeder.seedBaseline();
        authDataSeeder.seedBaseline();

        assertThat(permissionRepository.count()).isEqualTo(permsBefore);
        assertThat(tenantRepository.count()).isEqualTo(tenantsBefore);

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = "acme-" + suffix;
        String adminEmail = "admin-" + suffix + "@acme.test";
        String empEmail = "emp-" + suffix + "@acme.test";
        UUID createdTenantId = null;

        try {
            AuthTokenResponse adminSession = authService.registerTenant(new TenantRegisterRequest(
                    "Acme " + suffix, slug, "Acme Admin", adminEmail, "AdminPass123!"));
            createdTenantId = adminSession.user().tenantId();

            assertThat(adminSession.user().roles()).containsExactly("ADMIN");
            assertThat(roleRepository.findByTenantIdOrderByNameAsc(createdTenantId))
                    .extracting(r -> r.getName())
                    .containsExactlyInAnyOrder("ADMIN", "EMPLOYEE", "SUPPORT_AGENT");

            AuthTokenResponse empSession = authService.registerUser(
                    new RegisterRequest(slug, "Acme Employee", empEmail, "EmpPass123!"));
            assertThat(empSession.user().tenantId()).isEqualTo(createdTenantId);
            assertThat(empSession.user().roles()).containsExactly("EMPLOYEE");

            AuthTokenResponse loggedIn = authService.login(new LoginRequest(empEmail, "EmpPass123!"));
            AuthTokenResponse rotated = authService.refresh(new RefreshTokenRequest(loggedIn.refreshToken()));
            assertThat(rotated.refreshToken()).isNotEqualTo(loggedIn.refreshToken());

            // Reuse of already-rotated refresh token must fail and revoke family
            assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest(loggedIn.refreshToken())))
                    .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);

            RoleResponse customRole = rbacManagementService.createRole(
                    createdTenantId,
                    new CreateRoleRequest("HR_LEAD", "HR custom role", Set.of("DOCUMENT_READ", "RAG_CHAT")));
            assertThat(customRole.name()).isEqualTo("HR_LEAD");

            var updatedEmp = rbacManagementService.assignUserRoles(
                    createdTenantId,
                    empSession.user().id(),
                    new AssignUserRolesRequest(Set.of(customRole.id())));
            assertThat(updatedEmp.roles()).containsExactly("HR_LEAD");
            assertThat(updatedEmp.tokenVersion()).isGreaterThan(empSession.user().tokenVersion());
        } finally {
            if (createdTenantId != null) {
                jdbcTemplate.update("DELETE FROM auth_schema.refresh_tokens WHERE tenant_id = ?", createdTenantId);
                jdbcTemplate.update(
                        "DELETE FROM auth_schema.user_roles WHERE user_id IN "
                                + "(SELECT id FROM auth_schema.users WHERE tenant_id = ?)",
                        createdTenantId);
                jdbcTemplate.update("DELETE FROM auth_schema.users WHERE tenant_id = ?", createdTenantId);
                jdbcTemplate.update(
                        "DELETE FROM auth_schema.role_permissions WHERE role_id IN "
                                + "(SELECT id FROM auth_schema.roles WHERE tenant_id = ?)",
                        createdTenantId);
                jdbcTemplate.update("DELETE FROM auth_schema.roles WHERE tenant_id = ?", createdTenantId);
                jdbcTemplate.update("DELETE FROM auth_schema.tenants WHERE id = ?", createdTenantId);
            }
        }
    }
}
