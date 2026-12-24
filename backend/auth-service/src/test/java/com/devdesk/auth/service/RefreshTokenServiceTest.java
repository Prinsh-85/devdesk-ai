package com.devdesk.auth.service;

import com.devdesk.auth.config.AuthJwtProperties;
import com.devdesk.auth.entity.RefreshToken;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.repository.RefreshTokenRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TenantRepository tenantRepository;

    private AuthJwtProperties properties;
    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        properties = new AuthJwtProperties();
        properties.setRefreshTokenTtl(Duration.ofDays(7));
        service = new RefreshTokenService(refreshTokenRepository, userRepository, tenantRepository, properties);
    }

    @Test
    void issueNewToken_storesSha256HashInsteadOfRawToken() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        User user = User.builder().id(userId).tenantId(tenantId).build();

        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        RefreshTokenService.IssuedRefreshToken issued = service.issueNewToken(user);

        assertThat(issued.rawToken()).isNotBlank();
        assertThat(issued.entity().getTokenHash()).hasSize(64);
        assertThat(issued.entity().getTokenHash()).isNotEqualTo(issued.rawToken());
    }

    @Test
    void rotate_revokesOldTokenAndIssuesReplacement() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID family = UUID.randomUUID();
        String rawOld = "raw-refresh-token";
        String oldHash = RefreshTokenService.sha256Hex(rawOld);

        RefreshToken existing = RefreshToken.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .tenantId(tenantId)
                .tokenHash(oldHash)
                .tokenFamily(family)
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        User user = User.builder().id(userId).tenantId(tenantId).enabled(true).tokenVersion(1L).build();
        Tenant tenant = Tenant.builder().id(tenantId).status(TenantStatus.ACTIVE).build();

        when(refreshTokenRepository.findByTokenHash(oldHash)).thenReturn(Optional.of(existing));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        RefreshTokenService.RotatedRefreshResult result = service.rotate(rawOld);

        assertThat(result.newRawRefreshToken()).isNotBlank().isNotEqualTo(rawOld);
        assertThat(existing.isRevoked()).isTrue();
        assertThat(existing.getReplacedByTokenHash())
                .isEqualTo(RefreshTokenService.sha256Hex(result.newRawRefreshToken()));
    }

    @Test
    void rotate_revokesTokenFamilyAndBumpsTokenVersion_whenRevokedTokenReused() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID family = UUID.randomUUID();
        String reusedRaw = "stolen-reused-token";
        String reusedHash = RefreshTokenService.sha256Hex(reusedRaw);

        RefreshToken revokedToken = RefreshToken.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .tenantId(tenantId)
                .tokenHash(reusedHash)
                .tokenFamily(family)
                .expiresAt(Instant.now().plusSeconds(3600))
                .revokedAt(Instant.now().minusSeconds(60))
                .build();
        User user = User.builder().id(userId).tenantId(tenantId).enabled(true).tokenVersion(2L).build();

        when(refreshTokenRepository.findByTokenHash(reusedHash)).thenReturn(Optional.of(revokedToken));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.rotate(reusedRaw))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("revoked");

        verify(refreshTokenRepository).revokeAllActiveByTokenFamily(eq(family), any(Instant.class));
        assertThat(user.getTokenVersion()).isEqualTo(3L);
        verify(userRepository).save(user);
    }

    @Test
    void rotate_rejectsExpiredRefreshToken() {
        String raw = "expired-token";
        String hash = RefreshTokenService.sha256Hex(raw);
        RefreshToken expired = RefreshToken.builder()
                .id(UUID.randomUUID())
                .userId(UUID.randomUUID())
                .tenantId(UUID.randomUUID())
                .tokenHash(hash)
                .tokenFamily(UUID.randomUUID())
                .expiresAt(Instant.now().minusSeconds(10))
                .build();

        when(refreshTokenRepository.findByTokenHash(hash)).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.rotate(raw))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("expired");
        assertThat(expired.isRevoked()).isTrue();
    }
}
