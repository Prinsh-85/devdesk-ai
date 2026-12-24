package com.devdesk.auth;

import com.devdesk.auth.repository.PermissionRepository;
import com.devdesk.auth.repository.RefreshTokenRepository;
import com.devdesk.auth.repository.RoleRepository;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import com.devdesk.auth.security.JwtTokenService;
import com.devdesk.auth.service.AuthService;
import com.devdesk.auth.service.RbacManagementService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "eureka.client.enabled=false",
        "auth.bootstrap.seed-enabled=false"
})
class AuthServiceApplicationTests {

    @MockitoBean
    private TenantRepository tenantRepository;

    @MockitoBean
    private PermissionRepository permissionRepository;

    @MockitoBean
    private RoleRepository roleRepository;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private JwtTokenService jwtTokenService;

    @Autowired
    private AuthService authService;

    @Autowired
    private RbacManagementService rbacManagementService;

    @Test
    void contextLoads() {
        assertThat(jwtTokenService).isNotNull();
        assertThat(authService).isNotNull();
        assertThat(rbacManagementService).isNotNull();
    }
}
