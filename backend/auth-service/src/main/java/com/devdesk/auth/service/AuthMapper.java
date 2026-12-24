package com.devdesk.auth.service;

import com.devdesk.auth.dto.PermissionResponse;
import com.devdesk.auth.dto.RoleResponse;
import com.devdesk.auth.dto.TenantResponse;
import com.devdesk.auth.dto.UserSummaryResponse;
import com.devdesk.auth.entity.Permission;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.User;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps auth_schema JPA entities to immutable response DTOs without exposing password hashes.
 */
@Component
public class AuthMapper {

    public UserSummaryResponse toUserSummary(User user, Tenant tenant) {
        List<String> roles = user.getRoles().stream()
                .filter(Role::isActive)
                .map(Role::getName)
                .distinct()
                .sorted()
                .toList();

        List<String> permissions = user.getRoles().stream()
                .filter(Role::isActive)
                .flatMap(role -> role.getPermissions().stream())
                .map(Permission::getName)
                .distinct()
                .sorted()
                .toList();

        return new UserSummaryResponse(
                user.getId(),
                user.getTenantId(),
                tenant != null ? tenant.getSlug() : null,
                user.getFullName(),
                user.getEmail(),
                user.isEnabled(),
                user.getTokenVersion(),
                roles,
                permissions,
                user.getCreatedAt()
        );
    }

    public RoleResponse toRoleResponse(Role role) {
        List<String> permissionNames = role.getPermissions().stream()
                .map(Permission::getName)
                .sorted()
                .toList();
        return new RoleResponse(
                role.getId(),
                role.getTenantId(),
                role.getName(),
                role.getScope(),
                role.getDescription(),
                role.isActive(),
                role.isSystemProtected(),
                permissionNames,
                role.getCreatedAt(),
                role.getUpdatedAt()
        );
    }

    public PermissionResponse toPermissionResponse(Permission permission) {
        return new PermissionResponse(
                permission.getId(),
                permission.getName(),
                permission.getScope(),
                permission.getDescription()
        );
    }

    public TenantResponse toTenantResponse(Tenant tenant) {
        return new TenantResponse(
                tenant.getId(),
                tenant.getName(),
                tenant.getSlug(),
                tenant.getStatus(),
                tenant.isSystemPlatform(),
                tenant.getCreatedAt(),
                tenant.getUpdatedAt()
        );
    }
}
