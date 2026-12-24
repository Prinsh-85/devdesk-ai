package com.devdesk.auth.service;

import com.devdesk.auth.config.AuthJwtProperties;
import com.devdesk.auth.entity.RefreshToken;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.repository.RefreshTokenRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Issues, rotates, and revokes opaque refresh tokens stored as SHA-256 hashes,
 * including family-wide revocation on token reuse detection.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final AuthJwtProperties jwtProperties;

    public record IssuedRefreshToken(String rawToken, RefreshToken entity) {
    }

    public record RotatedRefreshResult(User user, Tenant tenant, String newRawRefreshToken) {
    }

    /**
     * Creates and persists a new opaque refresh token starting a new token family.
     */
    @Transactional
    public IssuedRefreshToken issueNewToken(User user) {
        return createAndSave(user.getId(), user.getTenantId(), UUID.randomUUID());
    }

    /**
     * Validates an incoming refresh token, detects reuse, revokes the old token, and issues a replacement.
     */
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public RotatedRefreshResult rotate(String rawRefreshToken) {
        if (!StringUtils.hasText(rawRefreshToken)) {
            throw new BadCredentialsException("Refresh token must not be blank");
        }

        Instant now = Instant.now();
        String incomingHash = sha256Hex(rawRefreshToken.trim());
        RefreshToken existing = refreshTokenRepository.findByTokenHash(incomingHash)
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));

        if (existing.isRevoked()) {
            // Replay/reuse of an already-rotated token: revoke the entire family and bump tokenVersion.
            log.warn("Refresh token reuse detected for userId='{}', family='{}'; revoking family",
                    existing.getUserId(), existing.getTokenFamily());
            refreshTokenRepository.revokeAllActiveByTokenFamily(existing.getTokenFamily(), now);
            userRepository.findById(existing.getUserId()).ifPresent(user -> {
                user.setTokenVersion(user.getTokenVersion() + 1);
                userRepository.save(user);
            });
            throw new BadCredentialsException("Refresh token has been revoked");
        }

        if (existing.isExpired(now)) {
            existing.setRevokedAt(now);
            refreshTokenRepository.save(existing);
            throw new BadCredentialsException("Refresh token has expired");
        }

        User user = userRepository.findById(existing.getUserId())
                .orElseThrow(() -> new BadCredentialsException("User not found"));
        Tenant tenant = tenantRepository.findById(existing.getTenantId())
                .orElseThrow(() -> new BadCredentialsException("Tenant not found"));

        if (!user.isEnabled() || tenant.getStatus() != TenantStatus.ACTIVE) {
            existing.setRevokedAt(now);
            refreshTokenRepository.save(existing);
            throw new BadCredentialsException("Account or tenant is inactive");
        }

        IssuedRefreshToken replacement = createAndSave(user.getId(), user.getTenantId(), existing.getTokenFamily());
        existing.setRevokedAt(now);
        existing.setReplacedByTokenHash(replacement.entity().getTokenHash());
        refreshTokenRepository.save(existing);

        return new RotatedRefreshResult(user, tenant, replacement.rawToken());
    }

    /**
     * Revokes a single presented refresh token (idempotent on logout).
     */
    @Transactional
    public void revokeToken(String rawRefreshToken) {
        if (!StringUtils.hasText(rawRefreshToken)) {
            return;
        }
        String hash = sha256Hex(rawRefreshToken.trim());
        refreshTokenRepository.findByTokenHash(hash).ifPresent(token -> {
            if (!token.isRevoked()) {
                token.setRevokedAt(Instant.now());
                refreshTokenRepository.save(token);
            }
        });
    }

    /**
     * Revokes all active refresh tokens for a user.
     */
    @Transactional
    public void revokeAllForUser(UUID userId) {
        refreshTokenRepository.revokeAllActiveByUserId(userId, Instant.now());
    }

    private IssuedRefreshToken createAndSave(UUID userId, UUID tenantId, UUID family) {
        byte[] randomBytes = new byte[32];
        SECURE_RANDOM.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String hash = sha256Hex(rawToken);

        RefreshToken entity = refreshTokenRepository.save(RefreshToken.builder()
                .userId(userId)
                .tenantId(tenantId)
                .tokenHash(hash)
                .tokenFamily(family)
                .expiresAt(Instant.now().plus(jwtProperties.getRefreshTokenTtl()))
                .build());

        return new IssuedRefreshToken(rawToken, entity);
    }

    static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
