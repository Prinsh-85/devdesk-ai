package com.devdesk.auth.repository;

import com.devdesk.auth.entity.Permission;
import com.devdesk.auth.entity.RoleScope;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link Permission} records in {@code auth_schema}.
 */
public interface PermissionRepository extends JpaRepository<Permission, UUID> {

    Optional<Permission> findByNameIgnoreCase(String name);

    List<Permission> findByNameIn(Collection<String> names);

    List<Permission> findByScopeOrderByNameAsc(RoleScope scope);

    List<Permission> findAllByOrderByNameAsc();
}
