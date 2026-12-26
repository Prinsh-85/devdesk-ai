package com.devdesk.document;

import com.devdesk.document.repository.DocumentRepository;
import com.devdesk.document.service.DocumentEventPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import software.amazon.awssdk.services.s3.S3Client;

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
class DocumentServiceApplicationTests {

    @MockitoBean
    private DocumentRepository documentRepository;

    @MockitoBean
    private S3Client s3Client;

    @MockitoBean
    private DocumentEventPublisher documentEventPublisher;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void contextLoads() {
    }
}
