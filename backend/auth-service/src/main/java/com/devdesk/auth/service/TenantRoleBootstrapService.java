package com.devdesk.auth.service;

import com.devdesk.auth.entity.Permission;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.RoleScope;
import com.devdesk.auth.repository.PermissionRepository;
import com.devdesk.auth.repository.RoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Idempotently seeds platform permissions and provisions database-driven starter roles
 * ({@code SUPER_ADMIN}, {@code ADMIN}, {@code EMPLOYEE}, {@code SUPPORT_AGENT}) without Java role enums.
 */
@Service
@RequiredArgsConstructor
public class TenantRoleBootstrapService {

    public static final String ROLE_SUPER_ADMIN = "SUPER_ADMIN";
    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_EMPLOYEE = "EMPLOYEE";
    public static final String ROLE_SUPPORT_AGENT = "SUPPORT_AGENT";

    private static final Map<String, PermissionSeed> PLATFORM_PERMISSIONS = new LinkedHashMap<>();
    private static final Map<String, PermissionSeed> TENANT_PERMISSIONS = new LinkedHashMap<>();

    static {
        PLATFORM_PERMISSIONS.put("TENANT_MANAGE",
                new PermissionSeed("Create, view, suspend, and reactivate company tenants"));
        PLATFORM_PERMISSIONS.put("PLATFORM_ANALYTICS_READ",
                new PermissionSeed("Read aggregate platform-wide SaaS metrics without tenant PII"));
        PLATFORM_PERMISSIONS.put("PLATFORM_ADMIN_MANAGE",
                new PermissionSeed("Manage platform SUPER_ADMIN operators inside the internal platform tenant"));
        PLATFORM_PERMISSIONS.put("PLATFORM_SETTINGS_MANAGE",
                new PermissionSeed("View non-secret platform security and isolation settings"));

        TENANT_PERMISSIONS.put("DOCUMENT_READ",
                new PermissionSeed("List and download authorized company documents"));
        TENANT_PERMISSIONS.put("DOCUMENT_UPLOAD",
                new PermissionSeed("Upload and configure access scopes for company documents"));
        TENANT_PERMISSIONS.put("DOCUMENT_DELETE",
                new PermissionSeed("Delete company documents and associated vectors"));
        TENANT_PERMISSIONS.put("RAG_CHAT",
                new PermissionSeed("Ask questions to the AI assistant and manage own chat history"));
        TENANT_PERMISSIONS.put("RAG_SEARCH",
                new PermissionSeed("Execute semantic similarity search across authorized documents"));
        TENANT_PERMISSIONS.put("TICKET_CREATE",
                new PermissionSeed("Create new support tickets"));
        TENANT_PERMISSIONS.put("TICKET_READ_OWN",
                new PermissionSeed("View and comment on own support tickets"));
        TENANT_PERMISSIONS.put("TICKET_READ_ASSIGNED",
                new PermissionSeed("View and work on assigned support tickets"));
        TENANT_PERMISSIONS.put("TICKET_READ_ALL",
                new PermissionSeed("View all support tickets within the tenant"));
        TENANT_PERMISSIONS.put("TICKET_ASSIGN",
                new PermissionSeed("Assign support tickets to support agents"));
        TENANT_PERMISSIONS.put("TICKET_UPDATE_STATUS",
                new PermissionSeed("Update support ticket workflow status and resolution"));
        TENANT_PERMISSIONS.put("USER_MANAGE",
                new PermissionSeed("Create, enable/disable, list, and assign roles to tenant users"));
        TENANT_PERMISSIONS.put("ROLE_MANAGE",
                new PermissionSeed("Create, list, update, and deactivate custom tenant roles"));
        TENANT_PERMISSIONS.put("ANALYTICS_READ",
                new PermissionSeed("View tenant analytics dashboard and metrics"));
        TENANT_PERMISSIONS.put("NOTIFICATION_READ",
                new PermissionSeed("Read own in-app notifications"));
    }

    private static final Set<String> ADMIN_PERMISSION_NAMES = TENANT_PERMISSIONS.keySet();
    private static final Set<String> EMPLOYEE_PERMISSION_NAMES = Set.of(
            "DOCUMENT_READ", "RAG_CHAT", "RAG_SEARCH", "TICKET_CREATE", "TICKET_READ_OWN", "NOTIFICATION_READ"
    );
    private static final Set<String> SUPPORT_AGENT_PERMISSION_NAMES = Set.of(
            "DOCUMENT_READ", "RAG_CHAT", "RAG_SEARCH", "TICKET_CREATE", "TICKET_READ_OWN",
            "TICKET_READ_ASSIGNED", "TICKET_UPDATE_STATUS", "NOTIFICATION_READ"
    );

    private final PermissionRepository permissionRepository;
    private final RoleRepository roleRepository;

    private record PermissionSeed(String description) {
    }

    @Transactional
    public void ensurePermissionsSeeded() {
        PLATFORM_PERMISSIONS.forEach((name, seed) -> upsertPermission(name, RoleScope.PLATFORM, seed.description()));
        TENANT_PERMISSIONS.forEach((name, seed) -> upsertPermission(name, RoleScope.TENANT, seed.description()));
    }

    @Transactional
    public Role ensurePlatformSuperAdminRole() {
        ensurePermissionsSeeded();
        Set<Permission> platformPerms = permissionRepository
                .findByNameIn(PLATFORM_PERMISSIONS.keySet())
                .stream()
                .collect(Collectors.toSet());

        return roleRepository.findByScopeAndNameIgnoreCase(RoleScope.PLATFORM, ROLE_SUPER_ADMIN)
                .map(existing -> {
                    Set<String> existingNames = existing.getPermissions().stream()
                            .map(Permission::getName)
                            .collect(Collectors.toSet());
                    if (!existingNames.containsAll(PLATFORM_PERMISSIONS.keySet())) {
                        Set<Permission> merged = new java.util.HashSet<>(existing.getPermissions());
                        merged.addAll(platformPerms);
                        existing.setPermissions(merged);
                        return roleRepository.save(existing);
                    }
                    return existing;
                })
                .orElseGet(() -> roleRepository.save(Role.builder()
                        .tenantId(null)
                        .name(ROLE_SUPER_ADMIN)
                        .scope(RoleScope.PLATFORM)
                        .description("Platform super administrator for SaaS tenant governance")
                        .active(true)
                        .systemProtected(true)
                        .permissions(platformPerms)
                        .build()));
    }

    /**
     * Provisions the three starter company roles (ADMIN, EMPLOYEE, SUPPORT_AGENT) for a tenant idempotently.
     */
    @Transactional
    public List<Role> provisionDefaultTenantRoles(UUID tenantId) {
        ensurePermissionsSeeded();

        Role admin = upsertTenantRole(
                tenantId,
                ROLE_ADMIN,
                "Company administrator managing users, dynamic roles, documents, tickets, and analytics",
                true,
                ADMIN_PERMISSION_NAMES
        );
        Role employee = upsertTenantRole(
                tenantId,
                ROLE_EMPLOYEE,
                "Company employee using RAG assistant and self-service support tickets",
                false,
                EMPLOYEE_PERMISSION_NAMES
        );
        Role supportAgent = upsertTenantRole(
                tenantId,
                ROLE_SUPPORT_AGENT,
                "Support agent resolving assigned employee support tickets",
                false,
                SUPPORT_AGENT_PERMISSION_NAMES
        );

        return List.of(admin, employee, supportAgent);
    }

    private Permission upsertPermission(String name, RoleScope scope, String description) {
        return permissionRepository.findByNameIgnoreCase(name)
                .orElseGet(() -> permissionRepository.save(Permission.builder()
                        .name(name)
                        .scope(scope)
                        .description(description)
                        .build()));
    }

    private Role upsertTenantRole(
            UUID tenantId,
            String roleName,
            String description,
            boolean systemProtected,
            Set<String> permissionNames) {
        return roleRepository.findByTenantIdAndNameIgnoreCase(tenantId, roleName)
                .orElseGet(() -> {
                    Set<Permission> perms = permissionRepository.findByNameIn(permissionNames)
                            .stream()
                            .collect(Collectors.toSet());
                    return roleRepository.save(Role.builder()
                            .tenantId(tenantId)
                            .name(roleName)
                            .scope(RoleScope.TENANT)
                            .description(description)
                            .active(true)
                            .systemProtected(systemProtected)
                            .permissions(perms)
                            .build());
                });
    }
}
