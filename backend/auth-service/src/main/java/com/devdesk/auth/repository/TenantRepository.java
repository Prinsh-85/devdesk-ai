package com.devdesk.auth.repository;

import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link Tenant} records in {@code auth_schema}.
 */
public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    Optional<Tenant> findBySlugIgnoreCase(String slug);

    boolean existsBySlugIgnoreCase(String slug);

    Optional<Tenant> findFirstBySystemPlatformTrue();

    List<Tenant> findAllByOrderByCreatedAtDesc();

    long countBySystemPlatformFalse();

    long countBySystemPlatformFalseAndStatus(TenantStatus status);
}
