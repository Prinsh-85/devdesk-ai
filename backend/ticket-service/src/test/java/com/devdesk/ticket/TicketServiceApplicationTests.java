package com.devdesk.ticket;

import com.devdesk.ticket.repository.TicketAuditLogRepository;
import com.devdesk.ticket.repository.TicketCommentRepository;
import com.devdesk.ticket.repository.TicketLinkRepository;
import com.devdesk.ticket.repository.TicketRepository;
import com.devdesk.ticket.service.TicketEventPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "eureka.client.enabled=false"
})
class TicketServiceApplicationTests {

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

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void contextLoads() {
    }
}
