package com.devdesk.ticket.security;

import com.devdesk.ticket.entity.Ticket;
import com.devdesk.ticket.entity.TicketLink;
import com.devdesk.ticket.entity.TicketPriority;
import com.devdesk.ticket.entity.TicketRelationshipType;
import com.devdesk.ticket.entity.TicketStatus;
import com.devdesk.ticket.repository.TicketAuditLogRepository;
import com.devdesk.ticket.repository.TicketCommentRepository;
import com.devdesk.ticket.repository.TicketLinkRepository;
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
    private TicketLinkRepository ticketLinkRepository;

    @MockitoBean
    private TicketAuditLogRepository ticketAuditLogRepository;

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

    @Test
    void closedTicketReturns409ConflictAcrossAllRolesAndMutatingEndpoints() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID emp1 = UUID.randomUUID();
        UUID agent = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();

        Ticket closedTicket = Ticket.builder()
                .id(ticketId)
                .tenantId(tenantA)
                .ticketNumber("TKT-CLOSED-HTTP")
                .title("Closed ticket")
                .description("Resolved and closed")
                .category("GENERAL")
                .priority(TicketPriority.MEDIUM)
                .status(TicketStatus.CLOSED)
                .createdBy(emp1)
                .assignedTo(agent)
                .build();
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantA)).thenReturn(Optional.of(closedTicket));

        List<String> fullPermissionTokens = List.of(
                signToken(UUID.randomUUID(), tenantA, "super@devdesk.local",
                        List.of("SUPER_ADMIN"),
                        List.of("TICKET_READ_ALL", "TICKET_ASSIGN", "TICKET_UPDATE_STATUS")),
                signToken(UUID.randomUUID(), tenantA, "admin@acme.com",
                        List.of("ADMIN"),
                        List.of("TICKET_READ_ALL", "TICKET_ASSIGN", "TICKET_UPDATE_STATUS")),
                signToken(agent, tenantA, "agent@acme.com",
                        List.of("SUPPORT_AGENT"),
                        List.of("TICKET_READ_ASSIGNED", "TICKET_ASSIGN", "TICKET_UPDATE_STATUS"))
        );

        for (String token : fullPermissionTokens) {
            mockMvc.perform(patch("/api/tickets/{id}/status", ticketId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"OPEN\",\"resolutionNote\":\"Reopen attempt\"}")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.errorCode").value("TICKET_ALREADY_CLOSED"))
                    .andExpect(jsonPath("$.message")
                            .value("This ticket is permanently closed and cannot be modified or reopened."));

            mockMvc.perform(patch("/api/tickets/{id}/assign", ticketId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"assignedTo\":\"" + agent + "\",\"assignedToName\":\"Agent\"}")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errorCode").value("TICKET_ALREADY_CLOSED"));

            mockMvc.perform(post("/api/tickets/{id}/comments", ticketId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"body\":\"Adding post-close comment\",\"internalNote\":false}")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errorCode").value("TICKET_ALREADY_CLOSED"));
        }

        // EMPLOYEE (ticket creator): RBAC blocks assign/status (403) and closure blocks comment (409)
        String empToken = signToken(emp1, tenantA, "emp1@acme.com",
                List.of("EMPLOYEE"), List.of("TICKET_CREATE", "TICKET_READ_OWN"));

        mockMvc.perform(post("/api/tickets/{id}/comments", ticketId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"Please reopen this\",\"internalNote\":false}")
                        .header("Authorization", "Bearer " + empToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.errorCode").value("TICKET_ALREADY_CLOSED"));

        mockMvc.perform(patch("/api/tickets/{id}/status", ticketId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"OPEN\"}")
                        .header("Authorization", "Bearer " + empToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/tickets/{id}/assign", ticketId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignedTo\":\"" + agent + "\"}")
                        .header("Authorization", "Bearer " + empToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void reportRelatedTicket_worksAcrossAuthorizedRolesAndRespectsTenantAndRecordIsolation() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        UUID emp1 = UUID.randomUUID();
        UUID emp2 = UUID.randomUUID();
        UUID agent = UUID.randomUUID();
        UUID closedTicketId = UUID.randomUUID();
        UUID newTicketId = UUID.randomUUID();

        Ticket closedTicket = Ticket.builder()
                .id(closedTicketId)
                .tenantId(tenantA)
                .ticketNumber("TKT-101")
                .title("Login not working")
                .description("Resolved")
                .category("ACCESS")
                .priority(TicketPriority.HIGH)
                .status(TicketStatus.CLOSED)
                .createdBy(emp1)
                .assignedTo(agent)
                .build();
        Ticket openTicket = Ticket.builder()
                .id(newTicketId)
                .tenantId(tenantA)
                .ticketNumber("TKT-145")
                .title("Login issue occurring again")
                .description("Still failing after closure")
                .category("ACCESS")
                .priority(TicketPriority.HIGH)
                .status(TicketStatus.OPEN)
                .createdBy(emp1)
                .build();

        when(ticketRepository.findByIdAndTenantId(closedTicketId, tenantA)).thenReturn(Optional.of(closedTicket));
        when(ticketRepository.findByIdAndTenantId(closedTicketId, tenantB)).thenReturn(Optional.empty());
        when(ticketRepository.findByIdAndTenantId(newTicketId, tenantA)).thenReturn(Optional.of(openTicket));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(newTicketId);
            }
            t.setCreatedAt(Instant.now());
            t.setUpdatedAt(Instant.now());
            return t;
        });
        when(ticketLinkRepository.save(any(TicketLink.class))).thenAnswer(inv -> {
            TicketLink l = inv.getArgument(0);
            l.setId(UUID.randomUUID());
            l.setCreatedAt(Instant.now());
            return l;
        });

        String emp1Token = signToken(emp1, tenantA, "emp1@acme.com",
                List.of("EMPLOYEE"), List.of("TICKET_CREATE", "TICKET_READ_OWN"));
        String emp2Token = signToken(emp2, tenantA, "emp2@acme.com",
                List.of("EMPLOYEE"), List.of("TICKET_CREATE", "TICKET_READ_OWN"));
        String agentToken = signToken(agent, tenantA, "agent@acme.com",
                List.of("SUPPORT_AGENT"), List.of("TICKET_CREATE", "TICKET_READ_ASSIGNED"));
        String adminToken = signToken(UUID.randomUUID(), tenantA, "admin@acme.com",
                List.of("ADMIN"), List.of("TICKET_CREATE", "TICKET_READ_ALL"));
        String superAdminToken = signToken(UUID.randomUUID(), tenantA, "super@devdesk.local",
                List.of("SUPER_ADMIN"), List.of("TICKET_CREATE", "TICKET_READ_ALL"));
        String tenantBToken = signToken(UUID.randomUUID(), tenantB, "admin@beta.com",
                List.of("ADMIN"), List.of("TICKET_CREATE", "TICKET_READ_ALL"));

        String body = "{\"title\":\"Login issue occurring again\",\"description\":\"Happening again\","
                + "\"category\":\"ACCESS\",\"priority\":\"HIGH\",\"relatedTicketId\":\"" + closedTicketId
                + "\",\"relationshipType\":\"FOLLOW_UP\"}";

        for (String token : List.of(emp1Token, agentToken, adminToken, superAdminToken)) {
            mockMvc.perform(post("/api/tickets")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("OPEN"));
        }

        // Another employee in same tenant who cannot read closedTicket gets 403
        mockMvc.perform(post("/api/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header("Authorization", "Bearer " + emp2Token))
                .andExpect(status().isForbidden());

        // Cross-tenant link attempt returns 404
        mockMvc.perform(post("/api/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header("Authorization", "Bearer " + tenantBToken))
                .andExpect(status().isNotFound());

        // Adding link directly from CLOSED source ticket returns 409; from OPEN -> CLOSED succeeds (201)
        mockMvc.perform(post("/api/tickets/{id}/links", closedTicketId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetTicketId\":\"" + newTicketId + "\",\"relationshipType\":\"RELATES_TO\"}")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("TICKET_ALREADY_CLOSED"));

        mockMvc.perform(post("/api/tickets/{id}/links", newTicketId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetTicketId\":\"" + closedTicketId + "\",\"relationshipType\":\"RELATES_TO\"}")
                        .header("Authorization", "Bearer " + emp1Token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.relationshipType").value("RELATES_TO"))
                .andExpect(jsonPath("$.linkedTicketNumber").value("TKT-101"));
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
