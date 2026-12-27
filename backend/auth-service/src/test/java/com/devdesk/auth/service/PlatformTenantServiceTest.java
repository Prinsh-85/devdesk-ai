package com.devdesk.auth.service;

import com.devdesk.auth.config.AuthJwtProperties;
import com.devdesk.auth.dto.CreatePlatformAdminRequest;
import com.devdesk.auth.dto.PlatformAnalyticsResponse;
import com.devdesk.auth.dto.PlatformSettingsResponse;
import com.devdesk.auth.dto.UserSummaryResponse;
import com.devdesk.auth.entity.Permission;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.RoleScope;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.exception.ConflictException;
import com.devdesk.auth.exception.ResourceNotFoundException;
import com.devdesk.auth.repository.PermissionRepository;
import com.devdesk.auth.repository.RefreshTokenRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlatformTenantServiceTest {

    @Mock
    private TenantRepository tenantRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PermissionRepository permissionRepository;

    @Mock
    private TenantRoleBootstrapService roleBootstrapService;

    @Mock
    private AuthService authService;

    @Mock
    private TokenStateCacheService tokenStateCacheService;

    private PasswordEncoder passwordEncoder;
    private PlatformTenantService service;
    private Tenant platformTenant;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        service = new PlatformTenantService(
                tenantRepository,
                userRepository,
                refreshTokenRepository,
                permissionRepository,
                roleBootstrapService,
                passwordEncoder,
                new AuthJwtProperties(),
                authService,
                new AuthMapper(),
                tokenStateCacheService
        );
        platformTenant = Tenant.builder()
                .id(UUID.randomUUID())
                .name("DevDesk Platform")
                .slug("platform")
                .status(TenantStatus.ACTIVE)
                .systemPlatform(true)
                .build();
    }

    @Test
    void getPlatformAnalytics_returnsAggregateCountsWithoutPii() {
        when(tenantRepository.findFirstBySystemPlatformTrue()).thenReturn(Optional.of(platformTenant));
        when(tenantRepository.countBySystemPlatformFalse()).thenReturn(5L);
        when(tenantRepository.countBySystemPlatformFalseAndStatus(TenantStatus.ACTIVE)).thenReturn(4L);
        when(tenantRepository.countBySystemPlatformFalseAndStatus(TenantStatus.SUSPENDED)).thenReturn(1L);
        when(userRepository.countCustomerTenantUsers()).thenReturn(42L);
        when(userRepository.countByTenantIdAndEnabledTrue(platformTenant.getId())).thenReturn(2L);

        PlatformAnalyticsResponse analytics = service.getPlatformAnalytics();

        assertThat(analytics.totalCompanyTenants()).isEqualTo(5L);
        assertThat(analytics.activeCompanyTenants()).isEqualTo(4L);
        assertThat(analytics.suspendedCompanyTenants()).isEqualTo(1L);
        assertThat(analytics.totalCompanyUsersCount()).isEqualTo(42L);
        assertThat(analytics.totalPlatformOperators()).isEqualTo(2L);
    }

    @Test
    void getPlatformSettings_returnsNonSecretSecurityMetadata() {
        when(tenantRepository.findFirstBySystemPlatformTrue()).thenReturn(Optional.of(platformTenant));
        when(permissionRepository.findByScopeOrderByNameAsc(RoleScope.PLATFORM)).thenReturn(List.of(
                Permission.builder().id(UUID.randomUUID()).name("TENANT_MANAGE").scope(RoleScope.PLATFORM).build(),
                Permission.builder().id(UUID.randomUUID()).name("PLATFORM_ANALYTICS_READ").scope(RoleScope.PLATFORM).build()
        ));

        PlatformSettingsResponse settings = service.getPlatformSettings();

        assertThat(settings.platformTenantSlug()).isEqualTo("platform");
        assertThat(settings.jwtSigningAlgorithm()).isEqualTo("RS256");
        assertThat(settings.platformPermissions()).hasSize(2);
    }

    @Test
    void createAndDisablePlatformAdmin_enforcesPlatformScopeAndLockoutGuards() {
        Role superAdminRole = Role.builder()
                .name("SUPER_ADMIN")
                .scope(RoleScope.PLATFORM)
                .active(true)
                .permissions(Set.of(Permission.builder().name("TENANT_MANAGE").scope(RoleScope.PLATFORM).build()))
                .build();

        when(tenantRepository.findFirstBySystemPlatformTrue()).thenReturn(Optional.of(platformTenant));
        when(userRepository.existsByEmailIgnoreCase("ops@devdesk.ai")).thenReturn(false);
        when(roleBootstrapService.ensurePlatformSuperAdminRole()).thenReturn(superAdminRole);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            if (u.getId() == null) {
                u.setId(UUID.randomUUID());
            }
            return u;
        });

        UserSummaryResponse created = service.createPlatformAdmin(
                new CreatePlatformAdminRequest("Platform Ops", "Ops@DevDesk.AI", "StrongPass123!"));

        assertThat(created.email()).isEqualTo("ops@devdesk.ai");
        assertThat(created.tenantId()).isEqualTo(platformTenant.getId());
        assertThat(created.roles()).containsExactly("SUPER_ADMIN");

        UUID actingUserId = UUID.randomUUID();
        assertThatThrownBy(() -> service.updatePlatformAdminStatus(actingUserId, actingUserId, false))
                .isInstanceOf(ConflictException.class);

        UUID customerUserId = UUID.randomUUID();
        when(userRepository.findByIdAndTenantId(customerUserId, platformTenant.getId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.updatePlatformAdminStatus(customerUserId, actingUserId, false))
                .isInstanceOf(ResourceNotFoundException.class);

        UUID otherPlatformAdminId = UUID.randomUUID();
        User otherAdmin = User.builder()
                .id(otherPlatformAdminId)
                .tenantId(platformTenant.getId())
                .fullName("Second Admin")
                .email("second@devdesk.ai")
                .passwordHash("hash")
                .enabled(true)
                .tokenVersion(1L)
                .roles(Set.of(superAdminRole))
                .build();
        when(userRepository.findByIdAndTenantId(otherPlatformAdminId, platformTenant.getId()))
                .thenReturn(Optional.of(otherAdmin));
        when(userRepository.countByTenantIdAndEnabledTrue(platformTenant.getId())).thenReturn(2L);

        UserSummaryResponse disabled = service.updatePlatformAdminStatus(otherPlatformAdminId, actingUserId, false);
        assertThat(disabled.enabled()).isFalse();
        assertThat(disabled.tokenVersion()).isEqualTo(2L);
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(otherPlatformAdminId), any(Instant.class));
        verify(tokenStateCacheService).evictUser(otherPlatformAdminId);
    }
}
