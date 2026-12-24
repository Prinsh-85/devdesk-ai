package com.devdesk.auth.repository;

import com.devdesk.auth.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for persisted refresh token hashes supporting rotation and revocation.
 */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("""
            UPDATE RefreshToken rt
            SET rt.revokedAt = :now
            WHERE rt.userId = :userId AND rt.revokedAt IS NULL
            """)
    int revokeAllActiveByUserId(@Param("userId") UUID userId, @Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE RefreshToken rt
            SET rt.revokedAt = :now
            WHERE rt.tokenFamily = :family AND rt.revokedAt IS NULL
            """)
    int revokeAllActiveByTokenFamily(@Param("family") UUID family, @Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE RefreshToken rt
            SET rt.revokedAt = :now
            WHERE rt.tenantId = :tenantId AND rt.revokedAt IS NULL
            """)
    int revokeAllActiveByTenantId(@Param("tenantId") UUID tenantId, @Param("now") Instant now);
}
