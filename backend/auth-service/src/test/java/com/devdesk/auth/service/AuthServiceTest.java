package com.devdesk.auth.service;

import com.devdesk.auth.config.AuthJwtProperties;
import com.devdesk.auth.config.RsaKeyConfig;
import com.devdesk.auth.dto.AuthTokenResponse;
import com.devdesk.auth.dto.LoginRequest;
import com.devdesk.auth.dto.RegisterRequest;
import com.devdesk.auth.dto.TenantRegisterRequest;
import com.devdesk.auth.entity.Permission;
import com.devdesk.auth.entity.RefreshToken;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.RoleScope;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.exception.ConflictException;
import com.devdesk.auth.exception.InvalidRequestException;
import com.devdesk.auth.repository.RoleRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import com.devdesk.auth.security.AuthenticatedPrincipal;
import com.devdesk.auth.security.JwtTokenService;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private TenantRepository tenantRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TenantRoleBootstrapService roleBootstrapService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private TokenStateCacheService tokenStateCacheService;

    private PasswordEncoder passwordEncoder;
    private JwtTokenService jwtTokenService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        AuthJwtProperties props = new AuthJwtProperties();
        RsaKeyConfig keyConfig = new RsaKeyConfig();
        RSAKey rsaKey = keyConfig.rsaSigningKey(props);
        jwtTokenService = new JwtTokenService(keyConfig.jwtEncoder(rsaKey), props);
        authService = new AuthService(
                tenantRepository,
                roleRepository,
                userRepository,
                roleBootstrapService,
                passwordEncoder,
                jwtTokenService,
                refreshTokenService,
                new AuthMapper(),
                tokenStateCacheService
        );
    }

    @Test
    void registerTenant_provisionsStarterRolesAndAdminUserWithBcryptHash() {
        UUID tenantId = UUID.randomUUID();
        Role adminRole = Role.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .name("ADMIN")
                .active(true)
                .permissions(Set.of(Permission.builder().name("USER_MANAGE").scope(RoleScope.TENANT).build()))
                .build();

        when(tenantRepository.existsBySlugIgnoreCase("acme")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("admin@acme.com")).thenReturn(false);
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> {
            Tenant t = inv.getArgument(0);
            t.setId(tenantId);
            return t;
        });
        when(roleBootstrapService.provisionDefaultTenantRoles(tenantId)).thenReturn(List.of(adminRole));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });
        when(refreshTokenService.issueNewToken(any(User.class)))
                .thenReturn(new RefreshTokenService.IssuedRefreshToken("refresh-raw", new RefreshToken()));

        AuthTokenResponse response = authService.registerTenant(new TenantRegisterRequest(
                "Acme Corp", "acme", "Alice Admin", "admin@acme.com", "StrongPass123!"));

        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.refreshToken()).isEqualTo("refresh-raw");
        assertThat(response.user().tenantId()).isEqualTo(tenantId);
        assertThat(response.user().roles()).containsExactly("ADMIN");
        assertThat(response.user().permissions()).containsExactly("USER_MANAGE");
    }

    @Test
    void registerUser_assignsEmployeeRoleOnlyAndRejectsPlatformTenant() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder().id(tenantId).slug("acme").status(TenantStatus.ACTIVE).build();
        Role employeeRole = Role.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .name("EMPLOYEE")
                .active(true)
                .permissions(Set.of(Permission.builder().name("RAG_CHAT").scope(RoleScope.TENANT).build()))
                .build();

        when(tenantRepository.findBySlugIgnoreCase("acme")).thenReturn(Optional.of(tenant));
        when(userRepository.existsByEmailIgnoreCase("bob@acme.com")).thenReturn(false);
        when(roleRepository.findByTenantIdAndNameIgnoreCase(tenantId, "EMPLOYEE"))
                .thenReturn(Optional.of(employeeRole));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });
        when(refreshTokenService.issueNewToken(any(User.class)))
                .thenReturn(new RefreshTokenService.IssuedRefreshToken("refresh-emp", new RefreshToken()));

        AuthTokenResponse response = authService.registerUser(
                new RegisterRequest("acme", "Bob User", "bob@acme.com", "Secret1234!"));
        assertThat(response.user().roles()).containsExactly("EMPLOYEE");

        Tenant platform = Tenant.builder().id(UUID.randomUUID()).slug("platform").systemPlatform(true).build();
        when(tenantRepository.findBySlugIgnoreCase("platform")).thenReturn(Optional.of(platform));
        assertThatThrownBy(() -> authService.registerUser(
                new RegisterRequest("platform", "Attacker", "evil@platform.com", "Secret1234!")))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void registerTenant_throwsConflict_whenSlugReservedOrDuplicate() {
        assertThatThrownBy(() -> authService.registerTenant(
                new TenantRegisterRequest("Platform", "platform", "A", "a@a.com", "Password123")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void login_rejectsBadPasswordAndSuspendedTenant() {
        UUID tenantId = UUID.randomUUID();
        User user = User.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .email("bob@acme.com")
                .passwordHash(passwordEncoder.encode("CorrectPass1!"))
                .enabled(true)
                .roles(Set.of(Role.builder().name("EMPLOYEE").active(true).build()))
                .build();

        when(userRepository.findByEmailIgnoreCase("bob@acme.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest("bob@acme.com", "WrongPass!")))
                .isInstanceOf(BadCredentialsException.class);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(
                Tenant.builder().id(tenantId).slug("acme").status(TenantStatus.SUSPENDED).build()));

        assertThatThrownBy(() -> authService.login(new LoginRequest("bob@acme.com", "CorrectPass1!")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("not active");
    }

    @Test
    void logoutAll_incrementsTokenVersionAndRevokesAllRefreshTokens() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        User user = User.builder().id(userId).tenantId(tenantId).tokenVersion(4L).build();
        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user));

        AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                userId, tenantId, "acme", "bob@acme.com", "TENANT", List.of("EMPLOYEE"), List.of(), 4L);

        authService.logoutAll(principal);

        assertThat(user.getTokenVersion()).isEqualTo(5L);
        verify(userRepository).save(user);
        verify(refreshTokenService).revokeAllForUser(userId);
    }
}
