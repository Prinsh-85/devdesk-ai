package com.devdesk.ticket.service;

import com.devdesk.ticket.dto.AssignTicketRequest;
import com.devdesk.ticket.dto.CreateTicketCommentRequest;
import com.devdesk.ticket.dto.CreateTicketLinkRequest;
import com.devdesk.ticket.dto.CreateTicketRequest;
import com.devdesk.ticket.dto.TicketDetailResponse;
import com.devdesk.ticket.dto.TicketResponse;
import com.devdesk.ticket.dto.UpdateTicketStatusRequest;
import com.devdesk.ticket.entity.Ticket;
import com.devdesk.ticket.entity.TicketAuditLog;
import com.devdesk.ticket.entity.TicketComment;
import com.devdesk.ticket.entity.TicketLink;
import com.devdesk.ticket.entity.TicketPriority;
import com.devdesk.ticket.entity.TicketRelationshipType;
import com.devdesk.ticket.entity.TicketStatus;
import com.devdesk.ticket.exception.InvalidTicketOperationException;
import com.devdesk.ticket.exception.TicketClosedException;
import com.devdesk.ticket.exception.TicketNotFoundException;
import com.devdesk.ticket.repository.TicketAuditLogRepository;
import com.devdesk.ticket.repository.TicketCommentRepository;
import com.devdesk.ticket.repository.TicketLinkRepository;
import com.devdesk.ticket.repository.TicketRepository;
import com.devdesk.ticket.security.TenantContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    private static final UUID TENANT_A = UUID.randomUUID();
    private static final UUID EMPLOYEE_1_ID = UUID.randomUUID();
    private static final UUID EMPLOYEE_2_ID = UUID.randomUUID();
    private static final UUID AGENT_ID = UUID.randomUUID();
    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final UUID SUPER_ADMIN_ID = UUID.randomUUID();

    private static final TenantContext SUPER_ADMIN_A = new TenantContext(
            SUPER_ADMIN_ID, TENANT_A, "acme", "super@devdesk.local", "PLATFORM",
            Set.of("SUPER_ADMIN"),
            Set.of("TICKET_CREATE", "TICKET_READ_ALL", "TICKET_READ_ASSIGNED", "TICKET_READ_OWN",
                    "TICKET_ASSIGN", "TICKET_UPDATE_STATUS"),
            1L);
    private static final TenantContext ADMIN_A = new TenantContext(
            ADMIN_ID, TENANT_A, "acme", "admin@acme.com", "TENANT",
            Set.of("ADMIN"),
            Set.of("TICKET_CREATE", "TICKET_READ_ALL", "TICKET_READ_ASSIGNED", "TICKET_READ_OWN",
                    "TICKET_ASSIGN", "TICKET_UPDATE_STATUS"),
            1L);
    private static final TenantContext AGENT_A = new TenantContext(
            AGENT_ID, TENANT_A, "acme", "agent@acme.com", "TENANT",
            Set.of("SUPPORT_AGENT"),
            Set.of("TICKET_CREATE", "TICKET_READ_OWN", "TICKET_READ_ASSIGNED", "TICKET_UPDATE_STATUS"),
            1L);
    private static final TenantContext EMPLOYEE_1 = new TenantContext(
            EMPLOYEE_1_ID, TENANT_A, "acme", "emp1@acme.com", "TENANT",
            Set.of("EMPLOYEE"), Set.of("TICKET_CREATE", "TICKET_READ_OWN"), 1L);
    private static final TenantContext EMPLOYEE_2 = new TenantContext(
            EMPLOYEE_2_ID, TENANT_A, "acme", "emp2@acme.com", "TENANT",
            Set.of("EMPLOYEE"), Set.of("TICKET_CREATE", "TICKET_READ_OWN"), 1L);

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private TicketCommentRepository commentRepository;

    @Mock
    private TicketLinkRepository ticketLinkRepository;

    @Mock
    private TicketAuditLogRepository auditLogRepository;

    @Mock
    private TicketEventPublisher eventPublisher;

    @InjectMocks
    private TicketService ticketService;

    @Test
    void createTicket_setsTenantAndCreatorFromContextAndPublishesEvent() {
        UUID generatedId = UUID.randomUUID();
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            t.setId(generatedId);
            t.setCreatedAt(Instant.now());
            t.setUpdatedAt(Instant.now());
            return t;
        });

        TicketResponse response = ticketService.createTicket(
                new CreateTicketRequest("VPN failure", "Cannot connect", "NETWORK", TicketPriority.HIGH),
                EMPLOYEE_1);

        assertThat(response.id()).isEqualTo(generatedId);
        assertThat(response.tenantId()).isEqualTo(TENANT_A);
        assertThat(response.createdBy()).isEqualTo(EMPLOYEE_1_ID);
        assertThat(response.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(response.priority()).isEqualTo(TicketPriority.HIGH);
        assertThat(response.ticketNumber()).startsWith("TKT-");
        verify(eventPublisher).publishTicketCreated(any(Ticket.class));
    }

    @Test
    void getTicket_enforcesRecordLevelAccessAndHidesInternalNotesFromEmployees() {
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = Ticket.builder()
                .id(ticketId)
                .tenantId(TENANT_A)
                .ticketNumber("TKT-1001")
                .title("Laptop slow")
                .description("High CPU")
                .category("HARDWARE")
                .priority(TicketPriority.MEDIUM)
                .status(TicketStatus.IN_PROGRESS)
                .createdBy(EMPLOYEE_1_ID)
                .assignedTo(AGENT_ID)
                .build();
        TicketComment publicComment = TicketComment.builder()
                .id(UUID.randomUUID()).tenantId(TENANT_A).ticket(ticket)
                .authorId(AGENT_ID).body("Restarted service").internalNote(false).createdAt(Instant.now()).build();
        TicketComment internalNote = TicketComment.builder()
                .id(UUID.randomUUID()).tenantId(TENANT_A).ticket(ticket)
                .authorId(AGENT_ID).body("Escalate to L2").internalNote(true).createdAt(Instant.now()).build();

        when(ticketRepository.findByIdAndTenantId(ticketId, TENANT_A)).thenReturn(Optional.of(ticket));
        when(commentRepository.findByTenantIdAndTicketIdOrderByCreatedAtAsc(TENANT_A, ticketId))
                .thenReturn(List.of(publicComment, internalNote));

        // Creator employee sees public comment only
        TicketDetailResponse creatorDetail = ticketService.getTicket(ticketId, EMPLOYEE_1);
        assertThat(creatorDetail.comments()).hasSize(1);
        assertThat(creatorDetail.comments().get(0).body()).isEqualTo("Restarted service");

        // Assigned support agent sees both public & internal comments
        TicketDetailResponse agentDetail = ticketService.getTicket(ticketId, AGENT_A);
        assertThat(agentDetail.comments()).hasSize(2);

        // Unrelated employee in same tenant is denied (403)
        assertThatThrownBy(() -> ticketService.getTicket(ticketId, EMPLOYEE_2))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void getTicket_throwsNotFound_whenTicketBelongsToDifferentTenant() {
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findByIdAndTenantId(ticketId, TENANT_A)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.getTicket(ticketId, ADMIN_A))
                .isInstanceOf(TicketNotFoundException.class);
    }

    @Test
    void assignAndUpdateStatus_emitsEventsAndEnforcesAssignedAgentRule() {
        UUID ticketId = UUID.randomUUID();
        UUID otherAgentId = UUID.randomUUID();
        Ticket ticket = Ticket.builder()
                .id(ticketId)
                .tenantId(TENANT_A)
                .ticketNumber("TKT-2002")
                .title("Access issue")
                .description("Need staging role")
                .category("ACCESS")
                .priority(TicketPriority.MEDIUM)
                .status(TicketStatus.OPEN)
                .createdBy(EMPLOYEE_1_ID)
                .build();
        when(ticketRepository.findByIdAndTenantId(ticketId, TENANT_A)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> inv.getArgument(0));

        TicketResponse assigned = ticketService.assignTicket(ticketId, new AssignTicketRequest(AGENT_ID), ADMIN_A);
        assertThat(assigned.assignedTo()).isEqualTo(AGENT_ID);
        assertThat(assigned.status()).isEqualTo(TicketStatus.IN_PROGRESS);
        verify(eventPublisher).publishTicketAssigned(ticket, ADMIN_ID);

        // Unassigned support agent cannot change status -> 403
        TenantContext otherAgent = new TenantContext(
                otherAgentId, TENANT_A, "acme", "other@acme.com", "TENANT",
                Set.of("SUPPORT_AGENT"),
                Set.of("TICKET_READ_ASSIGNED", "TICKET_UPDATE_STATUS"), 1L);
        assertThatThrownBy(() -> ticketService.updateStatus(
                ticketId, new UpdateTicketStatusRequest(TicketStatus.RESOLVED, "Done"), otherAgent))
                .isInstanceOf(AccessDeniedException.class);

        // Assigned support agent resolves ticket -> sets resolvedAt and emits status change
        TicketResponse resolved = ticketService.updateStatus(
                ticketId, new UpdateTicketStatusRequest(TicketStatus.RESOLVED, "Granted role"), AGENT_A);
        assertThat(resolved.status()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(resolved.resolvedAt()).isNotNull();
        verify(eventPublisher).publishTicketStatusChanged(ticket, TicketStatus.IN_PROGRESS, AGENT_ID);

        // Closing ticket permanently succeeds from RESOLVED -> CLOSED
        TicketResponse closed = ticketService.updateStatus(
                ticketId, new UpdateTicketStatusRequest(TicketStatus.CLOSED, "Closed after fix"), ADMIN_A);
        assertThat(closed.status()).isEqualTo(TicketStatus.CLOSED);

        // Closed ticket cannot be reopened or changed to any status
        assertThatThrownBy(() -> ticketService.updateStatus(
                ticketId, new UpdateTicketStatusRequest(TicketStatus.OPEN, null), ADMIN_A))
                .isInstanceOf(TicketClosedException.class)
                .hasMessage("This ticket is permanently closed and cannot be modified or reopened.");
        assertThatThrownBy(() -> ticketService.updateStatus(
                ticketId, new UpdateTicketStatusRequest(TicketStatus.RESOLVED, "Edit note"), ADMIN_A))
                .isInstanceOf(TicketClosedException.class);
    }

    @Test
    void closedTicket_isPermanentlyImmutableAcrossAllRolesAndOperations() {
        UUID ticketId = UUID.randomUUID();
        Ticket closedTicket = Ticket.builder()
                .id(ticketId)
                .tenantId(TENANT_A)
                .ticketNumber("TKT-CLOSED-1")
                .title("Locked ticket")
                .description("Original description")
                .category("ACCESS")
                .priority(TicketPriority.HIGH)
                .status(TicketStatus.CLOSED)
                .createdBy(EMPLOYEE_1_ID)
                .assignedTo(AGENT_ID)
                .resolutionNote("Done")
                .resolvedAt(Instant.now())
                .build();
        when(ticketRepository.findByIdAndTenantId(ticketId, TENANT_A)).thenReturn(Optional.of(closedTicket));

        List<TenantContext> privilegedContexts = List.of(SUPER_ADMIN_A, ADMIN_A, AGENT_A);
        for (TenantContext ctx : privilegedContexts) {
            assertThatThrownBy(() -> ticketService.updateStatus(
                    ticketId, new UpdateTicketStatusRequest(TicketStatus.OPEN, "Reopen"), ctx))
                    .isInstanceOf(TicketClosedException.class);
            assertThatThrownBy(() -> ticketService.updateStatus(
                    ticketId, new UpdateTicketStatusRequest(TicketStatus.IN_PROGRESS, "Resume"), ctx))
                    .isInstanceOf(TicketClosedException.class);
            assertThatThrownBy(() -> ticketService.updateStatus(
                    ticketId, new UpdateTicketStatusRequest(TicketStatus.CLOSED, "Mutate note"), ctx))
                    .isInstanceOf(TicketClosedException.class);
            assertThatThrownBy(() -> ticketService.assignTicket(
                    ticketId, new AssignTicketRequest(AGENT_ID, "Agent"), ctx))
                    .isInstanceOf(TicketClosedException.class);
            assertThatThrownBy(() -> ticketService.addComment(
                    ticketId, new CreateTicketCommentRequest("Follow up", false), ctx))
                    .isInstanceOf(TicketClosedException.class);
        }

        // Creator EMPLOYEE also cannot comment or reassign closed ticket
        assertThatThrownBy(() -> ticketService.addComment(
                ticketId, new CreateTicketCommentRequest("Please reopen", false), EMPLOYEE_1))
                .isInstanceOf(TicketClosedException.class);
        assertThatThrownBy(() -> ticketService.assignTicket(
                ticketId, new AssignTicketRequest(AGENT_ID), EMPLOYEE_1))
                .isInstanceOf(TicketClosedException.class);

        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(commentRepository, eventPublisher);
    }

    @Test
    void nonClosedLifecycle_continuesWorkingForAuthorizedUsers() {
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = Ticket.builder()
                .id(ticketId)
                .tenantId(TENANT_A)
                .ticketNumber("TKT-3003")
                .title("VPN access")
                .description("Configure VPN")
                .category("NETWORK")
                .priority(TicketPriority.MEDIUM)
                .status(TicketStatus.OPEN)
                .createdBy(EMPLOYEE_1_ID)
                .assignedTo(AGENT_ID)
                .build();
        when(ticketRepository.findByIdAndTenantId(ticketId, TENANT_A)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> inv.getArgument(0));
        when(commentRepository.save(any(TicketComment.class))).thenAnswer(inv -> {
            TicketComment comment = inv.getArgument(0);
            comment.setId(UUID.randomUUID());
            comment.setCreatedAt(Instant.now());
            return comment;
        });

        assertThat(ticketService.updateStatus(
                ticketId, new UpdateTicketStatusRequest(TicketStatus.IN_PROGRESS, null), AGENT_A).status())
                .isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(ticketService.updateStatus(
                ticketId, new UpdateTicketStatusRequest(TicketStatus.WAITING_FOR_CUSTOMER, null), AGENT_A).status())
                .isEqualTo(TicketStatus.WAITING_FOR_CUSTOMER);
        assertThat(ticketService.updateStatus(
                ticketId, new UpdateTicketStatusRequest(TicketStatus.RESOLVED, "Fixed"), AGENT_A).status())
                .isEqualTo(TicketStatus.RESOLVED);
        assertThat(ticketService.addComment(
                ticketId, new CreateTicketCommentRequest("Confirmed working", false), EMPLOYEE_1).body())
                .isEqualTo("Confirmed working");
        assertThat(ticketService.updateStatus(
                ticketId, new UpdateTicketStatusRequest(TicketStatus.CLOSED, "Confirmed closed"), ADMIN_A).status())
                .isEqualTo(TicketStatus.CLOSED);
    }

    @Test
    void createRelatedTicket_linksToClosedTicketWithoutModifyingClosedOriginal() {
        UUID closedId = UUID.randomUUID();
        UUID newId = UUID.randomUUID();
        Instant closedResolvedAt = Instant.now().minusSeconds(3600);
        Ticket closedOriginal = Ticket.builder()
                .id(closedId)
                .tenantId(TENANT_A)
                .ticketNumber("TKT-101")
                .title("Login not working")
                .description("Fixed")
                .category("ACCESS")
                .priority(TicketPriority.HIGH)
                .status(TicketStatus.CLOSED)
                .createdBy(EMPLOYEE_1_ID)
                .assignedTo(AGENT_ID)
                .resolvedAt(closedResolvedAt)
                .build();

        when(ticketRepository.findByIdAndTenantId(closedId, TENANT_A)).thenReturn(Optional.of(closedOriginal));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            t.setId(newId);
            t.setCreatedAt(Instant.now());
            t.setUpdatedAt(Instant.now());
            return t;
        });

        TicketResponse created = ticketService.createTicket(
                new CreateTicketRequest(
                        "Login issue occurring again",
                        "User still cannot sign in",
                        "ACCESS",
                        TicketPriority.HIGH,
                        closedId,
                        TicketRelationshipType.FOLLOW_UP),
                EMPLOYEE_1);

        assertThat(created.id()).isEqualTo(newId);
        assertThat(created.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(closedOriginal.getStatus()).isEqualTo(TicketStatus.CLOSED);
        assertThat(closedOriginal.getResolvedAt()).isEqualTo(closedResolvedAt);

        verify(ticketRepository, times(1)).save(any(Ticket.class));
        verify(ticketLinkRepository).save(any(TicketLink.class));
        verify(auditLogRepository, times(3)).save(any(TicketAuditLog.class));

        // Employee 2 without access to original ticket cannot create a link to it
        assertThatThrownBy(() -> ticketService.createTicket(
                new CreateTicketRequest(
                        "Related", "Desc", "ACCESS", TicketPriority.MEDIUM, closedId, TicketRelationshipType.RELATES_TO),
                EMPLOYEE_2))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void linkTicket_validatesSelfLinkClosedSourceAndSupportsAllRelationshipTypes() {
        UUID openId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        Ticket openTicket = Ticket.builder()
                .id(openId)
                .tenantId(TENANT_A)
                .ticketNumber("TKT-200")
                .title("Open issue")
                .status(TicketStatus.OPEN)
                .createdBy(EMPLOYEE_1_ID)
                .build();
        Ticket closedTarget = Ticket.builder()
                .id(targetId)
                .tenantId(TENANT_A)
                .ticketNumber("TKT-101")
                .title("Closed issue")
                .status(TicketStatus.CLOSED)
                .createdBy(EMPLOYEE_1_ID)
                .build();

        when(ticketRepository.findByIdAndTenantId(openId, TENANT_A)).thenReturn(Optional.of(openTicket));
        when(ticketRepository.findByIdAndTenantId(targetId, TENANT_A)).thenReturn(Optional.of(closedTarget));
        when(ticketLinkRepository.save(any(TicketLink.class))).thenAnswer(inv -> {
            TicketLink link = inv.getArgument(0);
            link.setId(UUID.randomUUID());
            link.setCreatedAt(Instant.now());
            return link;
        });

        assertThatThrownBy(() -> ticketService.linkTicket(
                openId, new CreateTicketLinkRequest(openId, TicketRelationshipType.RELATES_TO), EMPLOYEE_1))
                .isInstanceOf(InvalidTicketOperationException.class);

        assertThatThrownBy(() -> ticketService.linkTicket(
                targetId, new CreateTicketLinkRequest(openId, TicketRelationshipType.FOLLOW_UP), ADMIN_A))
                .isInstanceOf(TicketClosedException.class);

        for (TicketRelationshipType type : TicketRelationshipType.values()) {
            var response = ticketService.linkTicket(
                    openId, new CreateTicketLinkRequest(targetId, type), EMPLOYEE_1);
            assertThat(response.relationshipType()).isEqualTo(type);
            assertThat(response.linkedTicketId()).isEqualTo(targetId);
        }
    }

    @Test
    void addComment_rejectsInternalNoteFromPlainEmployee() {
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = Ticket.builder()
                .id(ticketId)
                .tenantId(TENANT_A)
                .createdBy(EMPLOYEE_1_ID)
                .build();
        when(ticketRepository.findByIdAndTenantId(ticketId, TENANT_A)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> ticketService.addComment(
                ticketId, new CreateTicketCommentRequest("Internal thoughts", true), EMPLOYEE_1))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(commentRepository);
    }
}
