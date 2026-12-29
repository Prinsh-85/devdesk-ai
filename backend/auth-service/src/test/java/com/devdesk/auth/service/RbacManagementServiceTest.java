package com.devdesk.auth.service;

import com.devdesk.auth.dto.AssignUserRolesRequest;
import com.devdesk.auth.dto.CreateRoleRequest;
import com.devdesk.auth.dto.RoleResponse;
import com.devdesk.auth.dto.UpdateRoleRequest;
import com.devdesk.auth.dto.UserSummaryResponse;
import com.devdesk.auth.entity.Permission;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.RoleScope;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.exception.ConflictException;
import com.devdesk.auth.exception.InvalidRequestException;
import com.devdesk.auth.repository.PermissionRepository;
import com.devdesk.auth.repository.RoleRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RbacManagementServiceTest {

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private PermissionRepository permissionRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TenantRepository tenantRepository;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private AuthEventPublisher authEventPublisher;

    @Mock
    private TokenStateCacheService tokenStateCacheService;

    private RbacManagementService rbacService;

    @BeforeEach
    void setUp() {
        rbacService = new RbacManagementService(
                roleRepository,
                permissionRepository,
                userRepository,
                tenantRepository,
                refreshTokenService,
                new AuthMapper(),
                authEventPublisher,
                tokenStateCacheService
        );
    }

    @Test
    void createRole_persistsCustomRoleAndRejectsPlatformPermissions() {
        UUID tenantId = UUID.randomUUID();
        Permission ragChat = Permission.builder().name("RAG_CHAT").scope(RoleScope.TENANT).build();
        when(roleRepository.findByTenantIdAndNameIgnoreCase(tenantId, "HR_MANAGER")).thenReturn(Optional.empty());
        when(permissionRepository.findByNameIn(Set.of("RAG_CHAT"))).thenReturn(List.of(ragChat));
        when(roleRepository.save(any(Role.class))).thenAnswer(inv -> {
            Role r = inv.getArgument(0);
            r.setId(UUID.randomUUID());
            return r;
        });

        RoleResponse created = rbacService.createRole(
                tenantId, new CreateRoleRequest("hr_manager", "HR staff", Set.of("RAG_CHAT")));

        assertThat(created.name()).isEqualTo("HR_MANAGER");
        assertThat(created.permissions()).containsExactly("RAG_CHAT");

        Permission platformPerm = Permission.builder().name("TENANT_MANAGE").scope(RoleScope.PLATFORM).build();
        when(roleRepository.findByTenantIdAndNameIgnoreCase(tenantId, "FAKE")).thenReturn(Optional.empty());
        when(permissionRepository.findByNameIn(Set.of("TENANT_MANAGE"))).thenReturn(List.of(platformPerm));

        assertThatThrownBy(() -> rbacService.createRole(
                tenantId, new CreateRoleRequest("FAKE", null, Set.of("TENANT_MANAGE"))))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void updateRole_incrementsTokenVersionForRoleHoldersAndProtectsAdminPermissions() {
        UUID tenantId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        Permission userManage = Permission.builder().name("USER_MANAGE").scope(RoleScope.TENANT).build();
        Permission roleManage = Permission.builder().name("ROLE_MANAGE").scope(RoleScope.TENANT).build();
        Permission docRead = Permission.builder().name("DOCUMENT_READ").scope(RoleScope.TENANT).build();

        Role customRole = Role.builder()
                .id(roleId)
                .tenantId(tenantId)
                .name("AUDITOR")
                .scope(RoleScope.TENANT)
                .active(true)
                .systemProtected(false)
                .build();

        when(roleRepository.findByIdAndTenantId(roleId, tenantId)).thenReturn(Optional.of(customRole));
        when(roleRepository.findByTenantIdAndNameIgnoreCase(tenantId, "AUDITOR")).thenReturn(Optional.of(customRole));
        when(permissionRepository.findByNameIn(Set.of("DOCUMENT_READ"))).thenReturn(List.of(docRead));
        when(roleRepository.save(any(Role.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.incrementTokenVersionForRole(eq(tenantId), eq(roleId), any(Instant.class))).thenReturn(2);

        RoleResponse updated = rbacService.updateRole(
                tenantId, roleId, new UpdateRoleRequest("AUDITOR", "Read-only", Set.of("DOCUMENT_READ")));
        assertThat(updated.permissions()).containsExactly("DOCUMENT_READ");
        verify(userRepository).incrementTokenVersionForRole(eq(tenantId), eq(roleId), any(Instant.class));

        UUID adminRoleId = UUID.randomUUID();
        Role adminRole = Role.builder()
                .id(adminRoleId)
                .tenantId(tenantId)
                .name("ADMIN")
                .scope(RoleScope.TENANT)
                .active(true)
                .systemProtected(true)
                .permissions(Set.of(userManage, roleManage))
                .build();
        when(roleRepository.findByIdAndTenantId(adminRoleId, tenantId)).thenReturn(Optional.of(adminRole));
        when(roleRepository.findByTenantIdAndNameIgnoreCase(tenantId, "ADMIN")).thenReturn(Optional.of(adminRole));

        assertThatThrownBy(() -> rbacService.updateRole(
                tenantId, adminRoleId, new UpdateRoleRequest("ADMIN", "Admin", Set.of("DOCUMENT_READ"))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("lockout");
    }

    @Test
    void deactivateRole_blocksSystemProtectedAndOrphanedUsers() {
        UUID tenantId = UUID.randomUUID();
        UUID adminRoleId = UUID.randomUUID();
        Role adminRole = Role.builder()
                .id(adminRoleId).tenantId(tenantId).name("ADMIN").active(true).systemProtected(true).build();
        when(roleRepository.findByIdAndTenantId(adminRoleId, tenantId)).thenReturn(Optional.of(adminRole));

        assertThatThrownBy(() -> rbacService.deactivateRole(tenantId, adminRoleId))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("System-protected");

        UUID customId = UUID.randomUUID();
        Role customRole = Role.builder()
                .id(customId).tenantId(tenantId).name("QA").active(true).systemProtected(false).build();
        when(roleRepository.findByIdAndTenantId(customId, tenantId)).thenReturn(Optional.of(customRole));
        when(userRepository.countEnabledUsersWithOnlyActiveRole(tenantId, customId)).thenReturn(1L);

        assertThatThrownBy(() -> rbacService.deactivateRole(tenantId, customId))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("no other active role");
    }

    @Test
    void assignUserRoles_blocksRemovingLastAdminAndInvalidatesOldTokensOnSuccess() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID adminRoleId = UUID.randomUUID();
        UUID empRoleId = UUID.randomUUID();

        Role adminRole = Role.builder()
                .id(adminRoleId).tenantId(tenantId).name("ADMIN").scope(RoleScope.TENANT).active(true).build();
        Role empRole = Role.builder()
                .id(empRoleId).tenantId(tenantId).name("EMPLOYEE").scope(RoleScope.TENANT).active(true).build();
        User adminUser = User.builder()
                .id(userId).tenantId(tenantId).email("admin@acme.com").enabled(true).tokenVersion(1L)
                .roles(Set.of(adminRole)).build();
        Tenant tenant = Tenant.builder().id(tenantId).slug("acme").build();

        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(adminUser));
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(roleRepository.findByTenantIdAndIdIn(tenantId, Set.of(empRoleId))).thenReturn(List.of(empRole));
        when(userRepository.countByTenantIdAndEnabledTrueAndRoles_NameIgnoreCaseAndRoles_ActiveTrue(tenantId, "ADMIN"))
                .thenReturn(1L);

        assertThatThrownBy(() -> rbacService.assignUserRoles(
                tenantId, userId, new AssignUserRolesRequest(Set.of(empRoleId))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("last active administrator");

        when(userRepository.countByTenantIdAndEnabledTrueAndRoles_NameIgnoreCaseAndRoles_ActiveTrue(tenantId, "ADMIN"))
                .thenReturn(2L);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserSummaryResponse updated = rbacService.assignUserRoles(
                tenantId, userId, new AssignUserRolesRequest(Set.of(empRoleId)));

        assertThat(updated.roles()).containsExactly("EMPLOYEE");
        assertThat(updated.tokenVersion()).isEqualTo(2L);
        verify(refreshTokenService).revokeAllForUser(userId);
        verify(authEventPublisher).publishUserRolesUpdated(adminUser, List.of("EMPLOYEE"));
    }

    @Test
    void activateRole_reactivatesInactiveRoleAndBumpsTokenVersion() {
        UUID tenantId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        Role inactiveRole = Role.builder()
                .id(roleId).tenantId(tenantId).name("EMPLOYEE").scope(RoleScope.TENANT).active(false).build();

        when(roleRepository.findByIdAndTenantId(roleId, tenantId)).thenReturn(Optional.of(inactiveRole));
        when(roleRepository.save(any(Role.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.incrementTokenVersionForRole(eq(tenantId), eq(roleId), any(Instant.class))).thenReturn(1);

        RoleResponse activated = rbacService.activateRole(tenantId, roleId);

        assertThat(activated.active()).isTrue();
        verify(userRepository).incrementTokenVersionForRole(eq(tenantId), eq(roleId), any(Instant.class));
    }

    @Test
    void deleteDeactivatedRole_removesInactiveCustomRoleAndDetachesHolders() {
        UUID tenantId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();

        Role activeRole = Role.builder()
                .id(roleId).tenantId(tenantId).name("HR_MANAGER").scope(RoleScope.TENANT).active(true).build();
        when(roleRepository.findByIdAndTenantId(roleId, tenantId)).thenReturn(Optional.of(activeRole));
        assertThatThrownBy(() -> rbacService.deleteDeactivatedRole(tenantId, roleId))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Deactivate role");

        Role inactiveRole = Role.builder()
                .id(roleId).tenantId(tenantId).name("HR_MANAGAR").scope(RoleScope.TENANT).active(false)
                .permissions(new HashSet<>(Set.of(Permission.builder().name("RAG_CHAT").scope(RoleScope.TENANT).build())))
                .build();
        Role otherRole = Role.builder()
                .id(UUID.randomUUID()).tenantId(tenantId).name("HR_MANAGER").scope(RoleScope.TENANT).active(true).build();
        User holder = User.builder()
                .id(UUID.randomUUID()).tenantId(tenantId).email("shiva@acme.com").enabled(true)
                .roles(new HashSet<>(Set.of(inactiveRole, otherRole)))
                .build();

        when(roleRepository.findByIdAndTenantId(roleId, tenantId)).thenReturn(Optional.of(inactiveRole));
        when(userRepository.countEnabledUsersWithOnlyActiveRole(tenantId, roleId)).thenReturn(0L);
        when(userRepository.findByTenantIdAndRoles_Id(tenantId, roleId)).thenReturn(List.of(holder));

        rbacService.deleteDeactivatedRole(tenantId, roleId);

        assertThat(holder.getRoles()).containsExactly(otherRole);
        assertThat(inactiveRole.getPermissions()).isEmpty();
        verify(userRepository).saveAll(List.of(holder));
        verify(roleRepository).delete(inactiveRole);
    }
}
