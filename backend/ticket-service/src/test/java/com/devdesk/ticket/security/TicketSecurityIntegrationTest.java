package com.devdesk.ticket.security;

import com.devdesk.ticket.entity.Ticket;
import com.devdesk.ticket.entity.TicketPriority;
import com.devdesk.ticket.entity.TicketStatus;
import com.devdesk.ticket.repository.TicketCommentRepository;
import com.devdesk.ticket.repository.TicketRepository;
import com.devdesk.ticket.service.TicketEventPublisher;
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
import org.springframework.http.MediaType;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "eureka.client.enabled=false"
})
class TicketSecurityIntegrationTest {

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
        JwtDecoder testTicketJwtDecoder(KeyPair testRsaKeyPair) {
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
    private TicketRepository ticketRepository;

    @MockitoBean
    private TicketCommentRepository ticketCommentRepository;

    @MockitoBean
    private TicketEventPublisher ticketEventPublisher;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void enforcesAuthenticationPermissionsAndRecordIsolation() throws Exception {
        mockMvc.perform(get("/api/tickets")).andExpect(status().isUnauthorized());

        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        UUID emp1 = UUID.randomUUID();
        UUID emp2 = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();

        String emp1Token = signToken(emp1, tenantA, "emp1@acme.com",
                List.of("EMPLOYEE"), List.of("TICKET_CREATE", "TICKET_READ_OWN"));
        String emp2Token = signToken(emp2, tenantA, "emp2@acme.com",
                List.of("EMPLOYEE"), List.of("TICKET_CREATE", "TICKET_READ_OWN"));
        String adminBToken = signToken(UUID.randomUUID(), tenantB, "admin@beta.com",
                List.of("ADMIN"), List.of("TICKET_READ_ALL", "TICKET_ASSIGN"));

        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            t.setId(ticketId);
            t.setCreatedAt(Instant.now());
            t.setUpdatedAt(Instant.now());
            return t;
        });

        mockMvc.perform(post("/api/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Printer jam\",\"description\":\"Floor 2\",\"priority\":\"LOW\"}")
                        .header("Authorization", "Bearer " + emp1Token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tenantId").value(tenantA.toString()))
                .andExpect(jsonPath("$.createdBy").value(emp1.toString()));

        Ticket stored = Ticket.builder()
                .id(ticketId)
                .tenantId(tenantA)
                .ticketNumber("TKT-9999")
                .title("Printer jam")
                .description("Floor 2")
                .category("GENERAL")
                .priority(TicketPriority.LOW)
                .status(TicketStatus.OPEN)
                .createdBy(emp1)
                .build();
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantA)).thenReturn(Optional.of(stored));
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantB)).thenReturn(Optional.empty());

        // Employee lacks TICKET_ASSIGN even if spoofing headers -> 403
        mockMvc.perform(patch("/api/tickets/{id}/assign", ticketId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignedTo\":\"" + UUID.randomUUID() + "\"}")
                        .header("Authorization", "Bearer " + emp1Token)
                        .header("X-Permissions", "TICKET_ASSIGN"))
                .andExpect(status().isForbidden());

        // Employee 2 in same tenant cannot view Employee 1's ticket -> 403
        mockMvc.perform(get("/api/tickets/{id}", ticketId)
                        .header("Authorization", "Bearer " + emp2Token))
                .andExpect(status().isForbidden());

        // Admin in Tenant B gets 404 even when spoofing X-Tenant-Id = tenantA
        mockMvc.perform(get("/api/tickets/{id}", ticketId)
                        .header("Authorization", "Bearer " + adminBToken)
                        .header("X-Tenant-Id", tenantA.toString()))
                .andExpect(status().isNotFound());
    }

    private String signToken(
            UUID userId, UUID tenantId, String email, List<String> roles, List<String> permissions) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("devdesk-ai-auth")
                .subject(userId.toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .claim(TenantContext.CLAIM_TENANT_ID, tenantId.toString())
                .claim(TenantContext.CLAIM_TENANT_SLUG, "tenant")
                .claim(TenantContext.CLAIM_EMAIL, email)
                .claim(TenantContext.CLAIM_SCOPE_TYPE, "TENANT")
                .claim(TenantContext.CLAIM_ROLES, roles)
                .claim(TenantContext.CLAIM_PERMISSIONS, permissions)
                .claim(TenantContext.CLAIM_TOKEN_VERSION, 1L)
                .build();

        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) testRsaKeyPair.getPrivate()));
        return jwt.serialize();
    }
}
