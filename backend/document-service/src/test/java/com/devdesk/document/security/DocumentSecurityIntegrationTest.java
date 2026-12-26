package com.devdesk.document.security;

import com.devdesk.document.entity.Document;
import com.devdesk.document.repository.DocumentRepository;
import com.devdesk.document.service.DocumentEventPublisher;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "storage.s3.endpoint=http://localhost:9000",
        "storage.s3.bucket=devdesk-documents",
        "storage.s3.region=us-east-1",
        "storage.s3.access-key=test-access-key",
        "storage.s3.secret-key=test-secret-key"
})
class DocumentSecurityIntegrationTest {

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
        JwtDecoder testJwtDecoder(KeyPair testRsaKeyPair) {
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
    private DocumentRepository documentRepository;

    @MockitoBean
    private S3Client s3Client;

    @MockitoBean
    private DocumentEventPublisher documentEventPublisher;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void rejectsUnauthenticatedRequestsWith401() throws Exception {
        mockMvc.perform(get("/api/documents"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void enforcesPermissionsAndRoleRestrictionsAndIgnoresSpoofedTenantHeaders() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        UUID adminAId = UUID.randomUUID();

        String employeeAToken = signToken(
                UUID.randomUUID(), tenantA, "acme",
                List.of("EMPLOYEE"), List.of("DOCUMENT_READ"));
        String adminAToken = signToken(
                adminAId, tenantA, "acme",
                List.of("ADMIN"), List.of("DOCUMENT_UPLOAD", "DOCUMENT_READ", "DOCUMENT_DELETE"));
        String adminBToken = signToken(
                UUID.randomUUID(), tenantB, "beta",
                List.of("ADMIN"), List.of("DOCUMENT_UPLOAD", "DOCUMENT_READ", "DOCUMENT_DELETE"));

        MockMultipartFile file = new MockMultipartFile(
                "file", "policy.pdf", "application/pdf", "%PDF-1.7 policy".getBytes(StandardCharsets.UTF_8));

        // EMPLOYEE without DOCUMENT_UPLOAD permission cannot upload (even if spoofing X-Roles header)
        mockMvc.perform(multipart("/api/documents/upload")
                        .file(file)
                        .header("Authorization", "Bearer " + employeeAToken)
                        .header("X-Roles", "ADMIN")
                        .header("X-Permissions", "DOCUMENT_UPLOAD"))
                .andExpect(status().isForbidden());

        // ADMIN in Tenant A uploads ADMIN-only doc under tenants/<tenantA>/documents/...
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> {
            Document d = inv.getArgument(0);
            d.setId(docId);
            return d;
        });

        mockMvc.perform(multipart("/api/documents/upload")
                        .file(file)
                        .param("allowedRoles", "ADMIN")
                        .header("Authorization", "Bearer " + adminAToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tenantId").value(tenantA.toString()))
                .andExpect(jsonPath("$.storageKey").value(
                        org.hamcrest.Matchers.startsWith("tenants/" + tenantA + "/documents/")));

        Document restrictedDoc = Document.builder()
                .id(docId)
                .tenantId(tenantA)
                .uploadedBy(adminAId)
                .allowedRoles(Set.of("ADMIN"))
                .originalFileName("policy.pdf")
                .storedFileName(docId + ".pdf")
                .contentType("application/pdf")
                .fileSize(15L)
                .storageKey("tenants/" + tenantA + "/documents/" + docId + ".pdf")
                .uploadedAt(Instant.now())
                .build();

        when(documentRepository.findByIdAndTenantId(docId, tenantA)).thenReturn(Optional.of(restrictedDoc));
        when(documentRepository.findByIdAndTenantId(docId, tenantB)).thenReturn(Optional.empty());

        // EMPLOYEE in Tenant A cannot download ADMIN-only doc -> 403
        mockMvc.perform(get("/api/documents/{id}/download", docId)
                        .header("Authorization", "Bearer " + employeeAToken))
                .andExpect(status().isForbidden());

        // ADMIN in Tenant B gets 404 even when spoofing X-Tenant-Id = tenantA
        mockMvc.perform(get("/api/documents/{id}/download", docId)
                        .header("Authorization", "Bearer " + adminBToken)
                        .header("X-Tenant-Id", tenantA.toString()))
                .andExpect(status().isNotFound());

        // ADMIN in Tenant A downloads successfully -> 200
        when(s3Client.getObject(any(GetObjectRequest.class))).thenReturn(new ResponseInputStream<>(
                GetObjectResponse.builder().contentLength(15L).build(),
                AbortableInputStream.create(new ByteArrayInputStream("%PDF-1.7 policy".getBytes(StandardCharsets.UTF_8)))
        ));
        mockMvc.perform(get("/api/documents/{id}/download", docId)
                        .header("Authorization", "Bearer " + adminAToken))
                .andExpect(status().isOk());
    }

    private String signToken(
            UUID userId, UUID tenantId, String tenantSlug, List<String> roles, List<String> permissions) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("devdesk-ai-auth")
                .subject(userId.toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .claim(TenantContext.CLAIM_TENANT_ID, tenantId.toString())
                .claim(TenantContext.CLAIM_TENANT_SLUG, tenantSlug)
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
