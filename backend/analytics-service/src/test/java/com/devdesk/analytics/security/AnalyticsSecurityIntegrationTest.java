package com.devdesk.analytics.security;

import com.devdesk.analytics.repository.DocumentMetricRepository;
import com.devdesk.analytics.repository.TicketMetricRepository;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=false"
})
class AnalyticsSecurityIntegrationTest {

    @TestConfiguration
    static class Rs256TestConfig {

        @Bean
        KeyPair testRsaKeyPair() throws Exception {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        }

        @Bean
        @Primary
        JwtDecoder testAnalyticsJwtDecoder(KeyPair testRsaKeyPair) {
            NimbusJwtDecoder decoder = NimbusJwtDecoder
                    .withPublicKey((RSAPublicKey) testRsaKeyPair.getPublic())
                    .build();
            decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("devdesk-ai-auth"));
            return decoder;
        }
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private KeyPair testRsaKeyPair;

    @MockitoBean
    private TicketMetricRepository ticketMetricRepository;

    @MockitoBean
    private DocumentMetricRepository documentMetricRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void enforcesAnalyticsPermissionAndTenantIsolation() throws Exception {
        mockMvc.perform(get("/api/analytics/overview")).andExpect(status().isUnauthorized());

        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();

        String employeeToken = signToken(UUID.randomUUID(), tenantA, List.of("EMPLOYEE"), List.of("TICKET_CREATE"));
        String adminBToken = signToken(UUID.randomUUID(), tenantB, List.of("ADMIN"), List.of("ANALYTICS_READ"));

        // EMPLOYEE without ANALYTICS_READ returns 403 even if spoofing headers
        mockMvc.perform(get("/api/analytics/overview")
                        .header("Authorization", "Bearer " + employeeToken)
                        .header("X-Permissions", "ANALYTICS_READ")
                        .header("X-Roles", "ADMIN"))
                .andExpect(status().isForbidden());

        // ADMIN in Tenant B queries Tenant B metrics only, ignoring X-Tenant-Id = tenantA
        when(ticketMetricRepository.findAllByTenantId(tenantB)).thenReturn(List.of());
        when(documentMetricRepository.findAllByTenantIdAndDeletedFalse(tenantB)).thenReturn(List.of());

        mockMvc.perform(get("/api/analytics/overview")
                        .header("Authorization", "Bearer " + adminBToken)
                        .header("X-Tenant-Id", tenantA.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(tenantB.toString()))
                .andExpect(jsonPath("$.totalTickets").value(0));
    }

    private String signToken(
            UUID userId, UUID tenantId, List<String> roles, List<String> permissions) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("devdesk-ai-auth")
                .subject(userId.toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .claim(TenantContext.CLAIM_TENANT_ID, tenantId.toString())
                .claim(TenantContext.CLAIM_TENANT_SLUG, "tenant")
                .claim(TenantContext.CLAIM_ROLES, roles)
                .claim(TenantContext.CLAIM_PERMISSIONS, permissions)
                .build();

        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) testRsaKeyPair.getPrivate()));
        return jwt.serialize();
    }
}
