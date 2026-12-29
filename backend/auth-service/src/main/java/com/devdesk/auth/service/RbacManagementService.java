package com.devdesk.auth.service;

import com.devdesk.auth.dto.AssignUserRolesRequest;
import com.devdesk.auth.dto.CreateRoleRequest;
import com.devdesk.auth.dto.PermissionResponse;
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
import com.devdesk.auth.exception.ResourceNotFoundException;
import com.devdesk.auth.repository.PermissionRepository;
import com.devdesk.auth.repository.RoleRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Tenant-scoped ADMIN service for managing database-driven dynamic roles, permissions,
 * and user role assignments with lockout protections and immediate tokenVersion invalidation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RbacManagementService {

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final RefreshTokenService refreshTokenService;
    private final AuthMapper authMapper;
    private final AuthEventPublisher authEventPublisher;
    private final TokenStateCacheService tokenStateCacheService;

    @Transactional(readOnly = true)
    public List<PermissionResponse> listTenantPermissions() {
        return permissionRepository.findByScopeOrderByNameAsc(RoleScope.TENANT).stream()
                .map(authMapper::toPermissionResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> listRoles(UUID tenantId) {
        return roleRepository.findByTenantIdOrderByNameAsc(tenantId).stream()
                .map(authMapper::toRoleResponse)
                .toList();
    }

    @Transactional
    public RoleResponse createRole(UUID tenantId, CreateRoleRequest request) {
        String normalizedName = request.name().trim().toUpperCase(Locale.ROOT);
        if (TenantRoleBootstrapService.ROLE_SUPER_ADMIN.equals(normalizedName)) {
            throw new InvalidRequestException("Role name 'SUPER_ADMIN' is reserved for platform scope");
        }
        if (roleRepository.findByTenantIdAndNameIgnoreCase(tenantId, normalizedName).isPresent()) {
            throw new ConflictException("Role already exists in tenant: " + normalizedName);
        }

        Set<Permission> permissions = resolveTenantPermissions(request.permissionNames());
        Role saved = roleRepository.save(Role.builder()
                .tenantId(tenantId)
                .name(normalizedName)
                .scope(RoleScope.TENANT)
                .description(request.description() != null ? request.description().trim() : null)
                .active(true)
                .systemProtected(false)
                .permissions(permissions)
                .build());

        log.info("Created dynamic role name='{}', roleId='{}', tenantId='{}'",
                saved.getName(), saved.getId(), tenantId);
        return authMapper.toRoleResponse(saved);
    }

    @Transactional
    public RoleResponse updateRole(UUID tenantId, UUID roleId, UpdateRoleRequest request) {
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + roleId));

        String normalizedName = request.name().trim().toUpperCase(Locale.ROOT);
        if (TenantRoleBootstrapService.ROLE_SUPER_ADMIN.equals(normalizedName)) {
            throw new InvalidRequestException("Role name 'SUPER_ADMIN' is reserved for platform scope");
        }
        if (role.isSystemProtected() && !role.getName().equals(normalizedName)) {
            throw new ConflictException("System-protected role '" + role.getName() + "' cannot be renamed");
        }

        roleRepository.findByTenantIdAndNameIgnoreCase(tenantId, normalizedName)
                .filter(existing -> !existing.getId().equals(roleId))
                .ifPresent(existing -> {
                    throw new ConflictException("Another role already uses name: " + normalizedName);
                });

        Set<Permission> permissions = resolveTenantPermissions(request.permissionNames());
        if (role.isSystemProtected() && TenantRoleBootstrapService.ROLE_ADMIN.equals(role.getName())) {
            Set<String> permNames = permissions.stream().map(Permission::getName).collect(java.util.stream.Collectors.toSet());
            if (!permNames.contains("USER_MANAGE") || !permNames.contains("ROLE_MANAGE")) {
                throw new ConflictException(
                        "ADMIN role must retain USER_MANAGE and ROLE_MANAGE permissions to prevent tenant lockout");
            }
        }

        role.setName(normalizedName);
        role.setDescription(request.description() != null ? request.description().trim() : null);
        role.setPermissions(permissions);
        Role saved = roleRepository.save(role);

        // Invalidate existing access tokens for users holding this role so updated permissions apply immediately.
        int updatedUsers = userRepository.incrementTokenVersionForRole(tenantId, roleId, Instant.now());
        tokenStateCacheService.evictUsers(userRepository.findUserIdsByTenantIdAndRoleId(tenantId, roleId));
        log.info("Updated roleId='{}' in tenantId='{}'; invalidated tokens for {} users",
                roleId, tenantId, updatedUsers);

        return authMapper.toRoleResponse(saved);
    }

    @Transactional
    public RoleResponse deactivateRole(UUID tenantId, UUID roleId) {
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + roleId));

        if (role.isSystemProtected()) {
            throw new ConflictException("System-protected role '" + role.getName() + "' cannot be deactivated");
        }
        if (!role.isActive()) {
            return authMapper.toRoleResponse(role);
        }

        long orphanedUsers = userRepository.countEnabledUsersWithOnlyActiveRole(tenantId, roleId);
        if (orphanedUsers > 0) {
            throw new ConflictException(
                    "Cannot deactivate role '%s' because %d active user(s) have no other active role"
                            .formatted(role.getName(), orphanedUsers));
        }

        role.setActive(false);
        Role saved = roleRepository.save(role);
        int updatedUsers = userRepository.incrementTokenVersionForRole(tenantId, roleId, Instant.now());
        tokenStateCacheService.evictUsers(userRepository.findUserIdsByTenantIdAndRoleId(tenantId, roleId));
        log.info("Deactivated roleId='{}' in tenantId='{}'; invalidated tokens for {} users",
                roleId, tenantId, updatedUsers);
        return authMapper.toRoleResponse(saved);
    }

    @Transactional
    public RoleResponse activateRole(UUID tenantId, UUID roleId) {
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + roleId));

        if (role.isActive()) {
            return authMapper.toRoleResponse(role);
        }

        role.setActive(true);
        Role saved = roleRepository.save(role);
        int updatedUsers = userRepository.incrementTokenVersionForRole(tenantId, roleId, Instant.now());
        tokenStateCacheService.evictUsers(userRepository.findUserIdsByTenantIdAndRoleId(tenantId, roleId));
        log.info("Activated roleId='{}' in tenantId='{}'; invalidated tokens for {} users",
                roleId, tenantId, updatedUsers);
        return authMapper.toRoleResponse(saved);
    }

    @Transactional
    public void deleteDeactivatedRole(UUID tenantId, UUID roleId) {
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + roleId));

        if (role.isSystemProtected() || role.getScope() != RoleScope.TENANT) {
            throw new ConflictException("System-protected role '" + role.getName() + "' cannot be deleted");
        }
        if (role.isActive()) {
            throw new ConflictException("Deactivate role '" + role.getName() + "' before deleting it");
        }

        long orphanedUsers = userRepository.countEnabledUsersWithOnlyActiveRole(tenantId, roleId);
        if (orphanedUsers > 0) {
            throw new ConflictException(
                    "Cannot delete role '%s' because %d active user(s) have no other active role"
                            .formatted(role.getName(), orphanedUsers));
        }

        List<User> holders = userRepository.findByTenantIdAndRoles_Id(tenantId, roleId);
        if (!holders.isEmpty()) {
            for (User holder : holders) {
                holder.getRoles().removeIf(r -> roleId.equals(r.getId()));
            }
            userRepository.saveAll(holders);
            userRepository.flush();
        }

        role.getPermissions().clear();
        roleRepository.saveAndFlush(role);
        roleRepository.delete(role);
        log.info("Deleted deactivated roleId='{}' (name='{}') in tenantId='{}'",
                roleId, role.getName(), tenantId);
    }

    @Transactional(readOnly = true)
    public List<UserSummaryResponse> listUsers(UUID tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        return userRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(user -> authMapper.toUserSummary(user, tenant))
                .toList();
    }

    @Transactional
    public UserSummaryResponse assignUserRoles(
            UUID tenantId,
            UUID targetUserId,
            AssignUserRolesRequest request) {
        User user = userRepository.findByIdAndTenantId(targetUserId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found in tenant: " + targetUserId));
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        List<Role> requestedRoles = roleRepository.findByTenantIdAndIdIn(tenantId, request.roleIds());
        if (requestedRoles.size() != request.roleIds().size()) {
            throw new InvalidRequestException("One or more roleIds do not belong to the current tenant");
        }

        for (Role role : requestedRoles) {
            if (!role.isActive() || role.getScope() != RoleScope.TENANT) {
                throw new InvalidRequestException(
                        "Role '" + role.getName() + "' is inactive or invalid for tenant assignment");
            }
        }

        boolean currentlyAdmin = user.getRoles().stream()
                .anyMatch(r -> r.isActive() && TenantRoleBootstrapService.ROLE_ADMIN.equals(r.getName()));
        boolean willRemainAdmin = requestedRoles.stream()
                .anyMatch(r -> TenantRoleBootstrapService.ROLE_ADMIN.equals(r.getName()));

        if (currentlyAdmin && !willRemainAdmin && user.isEnabled()) {
            long activeAdminCount = userRepository
                    .countByTenantIdAndEnabledTrueAndRoles_NameIgnoreCaseAndRoles_ActiveTrue(
                            tenantId, TenantRoleBootstrapService.ROLE_ADMIN);
            if (activeAdminCount <= 1) {
                throw new ConflictException(
                        "Cannot remove ADMIN role from the last active administrator in the tenant");
            }
        }

        user.setRoles(new HashSet<>(requestedRoles));
        user.setTokenVersion(user.getTokenVersion() + 1);
        User saved = userRepository.save(user);
        refreshTokenService.revokeAllForUser(saved.getId());
        tokenStateCacheService.evictUser(saved.getId());

        List<String> assignedRoleNames = requestedRoles.stream()
                .map(Role::getName)
                .sorted()
                .toList();
        authEventPublisher.publishUserRolesUpdated(saved, assignedRoleNames);

        log.info("Updated roles for userId='{}' in tenantId='{}'; bumped tokenVersion={}",
                saved.getId(), tenantId, saved.getTokenVersion());
        return authMapper.toUserSummary(saved, tenant);
    }

    @Transactional
    public UserSummaryResponse updateUserStatus(
            UUID tenantId,
            UUID targetUserId,
            UUID actingUserId,
            boolean enabled) {
        if (!enabled && targetUserId.equals(actingUserId)) {
            throw new ConflictException("Administrators cannot disable their own account");
        }

        User user = userRepository.findByIdAndTenantId(targetUserId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found in tenant: " + targetUserId));
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        boolean isAdmin = user.getRoles().stream()
                .anyMatch(r -> r.isActive() && TenantRoleBootstrapService.ROLE_ADMIN.equals(r.getName()));
        if (!enabled && user.isEnabled() && isAdmin) {
            long activeAdminCount = userRepository
                    .countByTenantIdAndEnabledTrueAndRoles_NameIgnoreCaseAndRoles_ActiveTrue(
                            tenantId, TenantRoleBootstrapService.ROLE_ADMIN);
            if (activeAdminCount <= 1) {
                throw new ConflictException("Cannot disable the last active administrator in the tenant");
            }
        }

        user.setEnabled(enabled);
        user.setTokenVersion(user.getTokenVersion() + 1);
        User saved = userRepository.save(user);
        if (!enabled) {
            refreshTokenService.revokeAllForUser(saved.getId());
        }
        tokenStateCacheService.evictUser(saved.getId());

        log.info("Updated enabled={} for userId='{}' in tenantId='{}'; tokenVersion={}",
                enabled, saved.getId(), tenantId, saved.getTokenVersion());
        return authMapper.toUserSummary(saved, tenant);
    }

    private Set<Permission> resolveTenantPermissions(Set<String> rawNames) {
        Set<String> normalized = rawNames.stream()
                .filter(name -> name != null && !name.isBlank())
                .map(name -> name.trim().toUpperCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());

        if (normalized.isEmpty()) {
            throw new InvalidRequestException("At least one valid permission name is required");
        }

        List<Permission> found = permissionRepository.findByNameIn(normalized);
        if (found.size() != normalized.size()) {
            throw new InvalidRequestException("One or more requested permissions do not exist");
        }
        for (Permission permission : found) {
            if (permission.getScope() != RoleScope.TENANT) {
                throw new InvalidRequestException(
                        "Platform permission '" + permission.getName() + "' cannot be assigned to a tenant role");
            }
        }
        return new HashSet<>(found);
    }
}
