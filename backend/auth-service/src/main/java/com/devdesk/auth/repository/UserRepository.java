package com.devdesk.auth.repository;

import com.devdesk.auth.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for tenant-scoped {@link User} records in {@code auth_schema}.
 */
public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByIdAndTenantId(UUID id, UUID tenantId);

    List<User> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    long countByTenantIdAndEnabledTrueAndRoles_NameIgnoreCaseAndRoles_ActiveTrue(UUID tenantId, String roleName);

    @Query("""
            SELECT COUNT(DISTINCT u.id)
            FROM User u
            JOIN u.roles r
            WHERE u.tenantId = :tenantId
              AND u.enabled = true
              AND r.id = :roleId
              AND NOT EXISTS (
                  SELECT r2.id FROM u.roles r2
                  WHERE r2.id <> :roleId AND r2.active = true
              )
            """)
    long countEnabledUsersWithOnlyActiveRole(@Param("tenantId") UUID tenantId, @Param("roleId") UUID roleId);

    @Modifying
    @Query("""
            UPDATE User u
            SET u.tokenVersion = u.tokenVersion + 1,
                u.updatedAt = :now
            WHERE u.tenantId = :tenantId
              AND u.id IN (SELECT u2.id FROM User u2 JOIN u2.roles r WHERE r.id = :roleId)
            """)
    int incrementTokenVersionForRole(@Param("tenantId") UUID tenantId,
                                     @Param("roleId") UUID roleId,
                                     @Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE User u
            SET u.tokenVersion = u.tokenVersion + 1,
                u.updatedAt = :now
            WHERE u.tenantId = :tenantId
            """)
    int incrementTokenVersionForTenant(@Param("tenantId") UUID tenantId, @Param("now") Instant now);

    @Query("""
            SELECT DISTINCT u.id
            FROM User u
            JOIN u.roles r
            WHERE u.tenantId = :tenantId
              AND r.id = :roleId
            """)
    List<UUID> findUserIdsByTenantIdAndRoleId(@Param("tenantId") UUID tenantId, @Param("roleId") UUID roleId);

    @Query("""
            SELECT u.id
            FROM User u
            WHERE u.tenantId = :tenantId
            """)
    List<UUID> findUserIdsByTenantId(@Param("tenantId") UUID tenantId);

    @Query("""
            SELECT COUNT(u.id)
            FROM User u
            JOIN Tenant t ON t.id = u.tenantId
            WHERE t.systemPlatform = false
            """)
    long countCustomerTenantUsers();

    long countByTenantIdAndEnabledTrue(UUID tenantId);

    List<User> findByTenantIdAndRoles_Id(UUID tenantId, UUID roleId);
}
