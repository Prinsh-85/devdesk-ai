package com.devdesk.auth.service;

import com.devdesk.auth.config.AuthBootstrapProperties;
import com.devdesk.auth.entity.Role;
import com.devdesk.auth.entity.Tenant;
import com.devdesk.auth.entity.TenantStatus;
import com.devdesk.auth.entity.User;
import com.devdesk.auth.repository.TenantRepository;
import com.devdesk.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Set;

/**
 * Idempotently seeds permissions, platform tenant, starter company tenant, and optional
 * environment-configured bootstrap administrators on startup without creating duplicates.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "auth.bootstrap", name = "seed-enabled", havingValue = "true", matchIfMissing = true)
public class AuthDataSeeder implements ApplicationRunner {

    public static final String PLATFORM_TENANT_SLUG = "platform";
    public static final String DEFAULT_DEMO_TENANT_SLUG = "devdesk-demo";

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final TenantRoleBootstrapService roleBootstrapService;
    private final PasswordEncoder passwordEncoder;
    private final AuthBootstrapProperties bootstrapProperties;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedBaseline();
    }

    @Transactional
    public void seedBaseline() {
        roleBootstrapService.ensurePermissionsSeeded();

        Tenant platformTenant = tenantRepository.findBySlugIgnoreCase(PLATFORM_TENANT_SLUG)
                .orElseGet(() -> tenantRepository.save(Tenant.builder()
                        .name("DevDesk Platform")
                        .slug(PLATFORM_TENANT_SLUG)
                        .status(TenantStatus.ACTIVE)
                        .systemPlatform(true)
                        .build()));

        Role superAdminRole = roleBootstrapService.ensurePlatformSuperAdminRole();

        Tenant demoTenant = tenantRepository.findBySlugIgnoreCase(DEFAULT_DEMO_TENANT_SLUG)
                .orElseGet(() -> tenantRepository.save(Tenant.builder()
                        .name("DevDesk Demo Company")
                        .slug(DEFAULT_DEMO_TENANT_SLUG)
                        .status(TenantStatus.ACTIVE)
                        .systemPlatform(false)
                        .build()));

        roleBootstrapService.provisionDefaultTenantRoles(demoTenant.getId());

        seedOptionalBootstrapUser(
                platformTenant,
                superAdminRole,
                bootstrapProperties.getSuperAdminEmail(),
                bootstrapProperties.getSuperAdminPassword(),
                bootstrapProperties.getSuperAdminName()
        );

        if (StringUtils.hasText(bootstrapProperties.getDemoAdminEmail())
                && StringUtils.hasText(bootstrapProperties.getDemoAdminPassword())) {
            roleBootstrapService.provisionDefaultTenantRoles(demoTenant.getId()).stream()
                    .filter(r -> TenantRoleBootstrapService.ROLE_ADMIN.equals(r.getName()))
                    .findFirst()
                    .ifPresent(demoAdminRole -> seedOptionalBootstrapUser(
                            demoTenant,
                            demoAdminRole,
                            bootstrapProperties.getDemoAdminEmail(),
                            bootstrapProperties.getDemoAdminPassword(),
                            bootstrapProperties.getDemoAdminName()
                    ));
        }

        log.info("Auth baseline seeding verified idempotently (platformTenantId='{}', demoTenantId='{}')",
                platformTenant.getId(), demoTenant.getId());
    }

    private void seedOptionalBootstrapUser(
            Tenant tenant,
            Role role,
            String rawEmail,
            String rawPassword,
            String fullName) {
        if (!StringUtils.hasText(rawEmail) || !StringUtils.hasText(rawPassword)) {
            return;
        }
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            return;
        }
        userRepository.save(User.builder()
                .tenantId(tenant.getId())
                .fullName(StringUtils.hasText(fullName) ? fullName.trim() : email)
                .email(email)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .enabled(true)
                .tokenVersion(0L)
                .roles(Set.of(role))
                .build());
        log.info("Seeded bootstrap user email='{}' in tenant='{}'", email, tenant.getSlug());
    }
}
