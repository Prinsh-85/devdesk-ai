package com.devdesk.document.config;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.net.URI;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class S3ConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(S3Config.class);

    @Test
    void s3ClientBean_isConfiguredFromProperties() {
        contextRunner
                .withPropertyValues(
                        "storage.s3.endpoint=http://localhost:9000",
                        "storage.s3.bucket=devdesk-documents",
                        "storage.s3.region=us-east-1",
                        "storage.s3.access-key=test-access-key",
                        "storage.s3.secret-key=test-secret-key"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(S3Client.class);
                    assertThat(context).hasSingleBean(S3Properties.class);

                    S3Properties props = context.getBean(S3Properties.class);
                    assertThat(props.getEndpoint()).isEqualTo("http://localhost:9000");
                    assertThat(props.getBucket()).isEqualTo("devdesk-documents");
                    assertThat(props.getRegion()).isEqualTo("us-east-1");
                    assertThat(props.toString())
                            .doesNotContain("test-access-key")
                            .doesNotContain("test-secret-key");

                    S3Client s3Client = context.getBean(S3Client.class);
                    assertThat(s3Client.serviceClientConfiguration().endpointOverride())
                            .contains(URI.create("http://localhost:9000"));
                    assertThat(s3Client.serviceClientConfiguration().region())
                            .isEqualTo(Region.US_EAST_1);
                });
    }

    @Test
    void s3ClientBean_failsOnInvalidEndpointUri() {
        contextRunner
                .withPropertyValues(
                        "storage.s3.endpoint=localhost:9000",
                        "storage.s3.bucket=devdesk-documents",
                        "storage.s3.region=us-east-1",
                        "storage.s3.access-key=test-access-key",
                        "storage.s3.secret-key=test-secret-key"
                )
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void s3Properties_rejectsBlankRequiredFields() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            S3Properties props = new S3Properties();

            Set<ConstraintViolation<S3Properties>> violations = validator.validate(props);
            assertThat(violations).hasSize(5);
        }
    }
}
