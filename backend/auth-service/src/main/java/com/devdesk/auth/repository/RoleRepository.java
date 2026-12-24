package com.devdesk.auth.repository;

import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.RoleScope;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for dynamic database-driven {@link Role} records in {@code auth_schema}.
 */
public interface RoleRepository extends JpaRepository<Role, UUID> {

    List<Role> findByTenantIdOrderByNameAsc(UUID tenantId);

    List<Role> findByTenantIdAndActiveTrueOrderByNameAsc(UUID tenantId);

    Optional<Role> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<Role> findByTenantIdAndNameIgnoreCase(UUID tenantId, String name);

    Optional<Role> findByScopeAndNameIgnoreCase(RoleScope scope, String name);

    List<Role> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);
}
