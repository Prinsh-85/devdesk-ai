package com.devdesk.analytics;

import com.devdesk.analytics.repository.DocumentMetricRepository;
import com.devdesk.analytics.repository.TicketMetricRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=false"
})
class AnalyticsServiceApplicationTests {

    @MockitoBean
    private TicketMetricRepository ticketMetricRepository;

    @MockitoBean
    private DocumentMetricRepository documentMetricRepository;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void contextLoads() {
    }
}
