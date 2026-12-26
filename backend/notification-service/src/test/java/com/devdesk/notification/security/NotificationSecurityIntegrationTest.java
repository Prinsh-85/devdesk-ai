package com.devdesk.notification.security;

import com.devdesk.notification.repository.NotificationRepository;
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
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
class NotificationSecurityIntegrationTest {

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
        JwtDecoder testNotificationJwtDecoder(KeyPair testRsaKeyPair) {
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
    private NotificationRepository notificationRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void enforcesAuthPermissionsAndUserTenantIsolation() throws Exception {
        mockMvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());

        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        UUID userA = UUID.randomUUID();
        UUID notifId = UUID.randomUUID();

        String noPermToken = signToken(userA, tenantA, List.of("GUEST"), List.of("DOCUMENT_READ"));
        String userBToken = signToken(UUID.randomUUID(), tenantB, List.of("EMPLOYEE"), List.of("NOTIFICATION_READ"));
        String userAToken = signToken(userA, tenantA, List.of("EMPLOYEE"), List.of("NOTIFICATION_READ"));

        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + noPermToken)
                        .header("X-Permissions", "NOTIFICATION_READ"))
                .andExpect(status().isForbidden());

        when(notificationRepository.findByIdAndTenantIdAndRecipientUserId(notifId, tenantB, userA))
                .thenReturn(Optional.empty());

        mockMvc.perform(patch("/api/notifications/{id}/read", notifId)
                        .header("Authorization", "Bearer " + userBToken)
                        .header("X-Tenant-Id", tenantA.toString())
                        .header("X-User-Id", userA.toString()))
                .andExpect(status().isNotFound());

        when(notificationRepository.countByTenantIdAndRecipientUserIdAndReadFalse(tenantA, userA))
                .thenReturn(3L);
        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + userAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(3));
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
