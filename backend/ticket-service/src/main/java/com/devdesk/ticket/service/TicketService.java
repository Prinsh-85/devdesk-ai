package com.devdesk.ticket.service;

import com.devdesk.ticket.dto.AssignTicketRequest;
import com.devdesk.ticket.dto.CreateTicketCommentRequest;
import com.devdesk.ticket.dto.CreateTicketLinkRequest;
import com.devdesk.ticket.dto.CreateTicketRequest;
import com.devdesk.ticket.dto.TicketAuditLogResponse;
import com.devdesk.ticket.dto.TicketCommentResponse;
import com.devdesk.ticket.dto.TicketDetailResponse;
import com.devdesk.ticket.dto.TicketLinkResponse;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Business logic for multi-tenant support tickets with strict record-level authorization:
 * - {@code TICKET_READ_ALL}: full visibility within own tenant
 * - {@code TICKET_READ_ASSIGNED}: own created tickets plus tickets assigned to caller
 * - {@code TICKET_READ_OWN}: only tickets created by caller
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TicketService {

    private static final String DEFAULT_CATEGORY = "GENERAL";

    private final TicketRepository ticketRepository;
    private final TicketCommentRepository commentRepository;
    private final TicketLinkRepository ticketLinkRepository;
    private final TicketAuditLogRepository auditLogRepository;
    private final TicketEventPublisher eventPublisher;

    @Transactional
    public TicketResponse createTicket(CreateTicketRequest request, TenantContext context) {
        requireUserContext(context);

        Ticket relatedTarget = null;
        if (request.relatedTicketId() != null) {
            relatedTarget = findTenantTicketOrThrow(request.relatedTicketId(), context.tenantId());
            enforceReadAccess(relatedTarget, context);
        }

        String category = StringUtils.hasText(request.category())
                ? request.category().trim().toUpperCase(Locale.ROOT)
                : DEFAULT_CATEGORY;
        TicketPriority priority = (request.priority() != null) ? request.priority() : TicketPriority.MEDIUM;

        Ticket ticket = Ticket.builder()
                .tenantId(context.tenantId())
                .ticketNumber(generateTicketNumber())
                .title(request.title().trim())
                .description(request.description().trim())
                .category(category)
                .priority(priority)
                .status(TicketStatus.OPEN)
                .createdBy(context.userId())
                .build();

        Ticket saved = ticketRepository.save(ticket);
        recordAudit(
                saved.getTenantId(),
                saved.getId(),
                "TICKET_CREATED",
                context,
                "Created ticket " + saved.getTicketNumber() + " with status OPEN"
        );

        if (relatedTarget != null) {
            TicketRelationshipType relType = (request.relationshipType() != null)
                    ? request.relationshipType()
                    : TicketRelationshipType.FOLLOW_UP;
            createLinkRecord(saved, relatedTarget, relType, context);
        }

        log.info("Created ticket id='{}', number='{}', tenantId='{}', createdBy='{}'",
                saved.getId(), saved.getTicketNumber(), saved.getTenantId(), saved.getCreatedBy());
        eventPublisher.publishTicketCreated(saved);
        return TicketResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> listTickets(TicketStatus statusFilter, TenantContext context) {
        requireUserContext(context);

        List<Ticket> tickets;
        if (context.hasPermission("TICKET_READ_ALL")) {
            tickets = (statusFilter != null)
                    ? ticketRepository.findAllByTenantIdAndStatusOrderByCreatedAtDesc(context.tenantId(), statusFilter)
                    : ticketRepository.findAllByTenantIdOrderByCreatedAtDesc(context.tenantId());
        } else if (context.hasPermission("TICKET_READ_ASSIGNED")) {
            tickets = ticketRepository
                    .findAllByTenantIdAndCreatedByOrTenantIdAndAssignedToOrderByCreatedAtDesc(
                            context.tenantId(), context.userId(), context.tenantId(), context.userId());
        } else if (context.hasPermission("TICKET_READ_OWN")) {
            tickets = ticketRepository.findAllByTenantIdAndCreatedByOrderByCreatedAtDesc(
                    context.tenantId(), context.userId());
        } else {
            throw new AccessDeniedException("Missing ticket read permission");
        }

        return tickets.stream()
                .filter(ticket -> statusFilter == null || ticket.getStatus() == statusFilter)
                .map(TicketResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public TicketDetailResponse getTicket(UUID ticketId, TenantContext context) {
        requireUserContext(context);
        Ticket ticket = findTenantTicketOrThrow(ticketId, context.tenantId());
        enforceReadAccess(ticket, context);

        boolean canViewInternalNotes = canViewInternalNotes(context);
        List<TicketCommentResponse> comments = commentRepository
                .findByTenantIdAndTicketIdOrderByCreatedAtAsc(context.tenantId(), ticketId)
                .stream()
                .filter(comment -> canViewInternalNotes || !comment.isInternalNote())
                .map(TicketCommentResponse::from)
                .toList();

        List<TicketLink> outgoing = ticketLinkRepository
                .findByTenantIdAndSourceTicketIdOrderByCreatedAtDesc(context.tenantId(), ticketId);
        List<TicketLink> incoming = ticketLinkRepository
                .findByTenantIdAndTargetTicketIdOrderByCreatedAtDesc(context.tenantId(), ticketId);

        List<TicketLinkResponse> links = Stream.concat(outgoing.stream(), incoming.stream())
                .filter(link -> {
                    Ticket other = link.getSourceTicket().getId().equals(ticketId)
                            ? link.getTargetTicket()
                            : link.getSourceTicket();
                    return canReadTicket(other, context);
                })
                .map(link -> TicketLinkResponse.fromPerspective(link, ticketId))
                .toList();

        List<TicketAuditLogResponse> auditLogs = auditLogRepository
                .findByTenantIdAndTicketIdOrderByCreatedAtAsc(context.tenantId(), ticketId)
                .stream()
                .map(TicketAuditLogResponse::from)
                .toList();

        return new TicketDetailResponse(TicketResponse.from(ticket), comments, links, auditLogs);
    }

    @Transactional
    public TicketLinkResponse linkTicket(
            UUID ticketId, CreateTicketLinkRequest request, TenantContext context) {
        requireUserContext(context);
        Ticket sourceTicket = findTenantTicketOrThrow(ticketId, context.tenantId());
        enforceReadAccess(sourceTicket, context);
        validateTicketIsNotClosed(sourceTicket);

        if (ticketId.equals(request.targetTicketId())) {
            throw new InvalidTicketOperationException("A ticket cannot be linked to itself");
        }

        Ticket targetTicket = findTenantTicketOrThrow(request.targetTicketId(), context.tenantId());
        enforceReadAccess(targetTicket, context);

        if (ticketLinkRepository.existsByTenantIdAndSourceTicketIdAndTargetTicketIdAndRelationshipType(
                context.tenantId(), ticketId, request.targetTicketId(), request.relationshipType())) {
            throw new InvalidTicketOperationException("This ticket relationship already exists");
        }

        TicketLink saved = createLinkRecord(sourceTicket, targetTicket, request.relationshipType(), context);
        return TicketLinkResponse.fromPerspective(saved, ticketId);
    }

    @Transactional
    public TicketResponse assignTicket(UUID ticketId, AssignTicketRequest request, TenantContext context) {
        requireUserContext(context);
        Ticket ticket = findTenantTicketOrThrow(ticketId, context.tenantId());
        validateTicketIsNotClosed(ticket);

        TicketStatus previousStatus = ticket.getStatus();
        ticket.setAssignedTo(request.assignedTo());
        ticket.setAssignedToName(StringUtils.hasText(request.assignedToName()) ? request.assignedToName().trim() : null);
        if (ticket.getStatus() == TicketStatus.OPEN) {
            ticket.setStatus(TicketStatus.IN_PROGRESS);
        }

        Ticket saved = ticketRepository.save(ticket);
        recordAudit(
                saved.getTenantId(),
                saved.getId(),
                "TICKET_ASSIGNED",
                context,
                "Assigned ticket to " + (StringUtils.hasText(saved.getAssignedToName())
                        ? saved.getAssignedToName()
                        : saved.getAssignedTo())
        );
        log.info("Assigned ticket id='{}' to userId='{}' in tenantId='{}'",
                saved.getId(), saved.getAssignedTo(), saved.getTenantId());
        eventPublisher.publishTicketAssigned(saved, context.userId());
        if (previousStatus != saved.getStatus()) {
            eventPublisher.publishTicketStatusChanged(saved, previousStatus, context.userId());
        }
        return TicketResponse.from(saved);
    }

    @Transactional
    public TicketResponse updateStatus(UUID ticketId, UpdateTicketStatusRequest request, TenantContext context) {
        requireUserContext(context);
        Ticket ticket = findTenantTicketOrThrow(ticketId, context.tenantId());
        enforceStatusUpdateAccess(ticket, context);
        validateTicketIsNotClosed(ticket);

        TicketStatus previousStatus = ticket.getStatus();
        TicketStatus targetStatus = request.status();

        ticket.setStatus(targetStatus);
        if (StringUtils.hasText(request.resolutionNote())) {
            ticket.setResolutionNote(request.resolutionNote().trim());
        }

        if (targetStatus == TicketStatus.RESOLVED || targetStatus == TicketStatus.CLOSED) {
            if (ticket.getResolvedAt() == null) {
                ticket.setResolvedAt(Instant.now());
            }
        } else {
            ticket.setResolvedAt(null);
        }

        Ticket saved = ticketRepository.save(ticket);
        if (previousStatus != targetStatus) {
            recordAudit(
                    saved.getTenantId(),
                    saved.getId(),
                    "TICKET_STATUS_CHANGED",
                    context,
                    "Status changed from " + previousStatus + " to " + targetStatus
            );
        }
        log.info("Updated ticket id='{}' status {} -> {} in tenantId='{}'",
                saved.getId(), previousStatus, targetStatus, saved.getTenantId());
        if (previousStatus != targetStatus) {
            eventPublisher.publishTicketStatusChanged(saved, previousStatus, context.userId());
        }
        return TicketResponse.from(saved);
    }

    @Transactional
    public TicketCommentResponse addComment(
            UUID ticketId, CreateTicketCommentRequest request, TenantContext context) {
        requireUserContext(context);
        Ticket ticket = findTenantTicketOrThrow(ticketId, context.tenantId());
        enforceReadAccess(ticket, context);
        validateTicketIsNotClosed(ticket);

        if (request.internalNote() && !canViewInternalNotes(context)) {
            throw new AccessDeniedException("Only support agents or administrators can add internal notes");
        }

        TicketComment comment = TicketComment.builder()
                .tenantId(context.tenantId())
                .ticket(ticket)
                .authorId(context.userId())
                .authorEmail(context.email())
                .body(request.body().trim())
                .internalNote(request.internalNote())
                .build();

        TicketComment saved = commentRepository.save(comment);
        log.info("Added comment id='{}' (internal={}) to ticketId='{}' in tenantId='{}'",
                saved.getId(), saved.isInternalNote(), ticketId, context.tenantId());
        eventPublisher.publishTicketCommented(ticket, saved);
        return TicketCommentResponse.from(saved);
    }

    private Ticket findTenantTicketOrThrow(UUID ticketId, UUID tenantId) {
        return ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(() -> new TicketNotFoundException("Ticket not found with id: " + ticketId));
    }

    private void enforceReadAccess(Ticket ticket, TenantContext context) {
        if (!canReadTicket(ticket, context)) {
            throw new AccessDeniedException("You do not have permission to access this ticket");
        }
    }

    private boolean canReadTicket(Ticket ticket, TenantContext context) {
        if (context.hasPermission("TICKET_READ_ALL")) {
            return true;
        }
        boolean isCreator = context.userId().equals(ticket.getCreatedBy());
        boolean isAssignee = ticket.getAssignedTo() != null && context.userId().equals(ticket.getAssignedTo());

        if (context.hasPermission("TICKET_READ_ASSIGNED") && (isCreator || isAssignee)) {
            return true;
        }
        return context.hasPermission("TICKET_READ_OWN") && isCreator;
    }

    private TicketLink createLinkRecord(
            Ticket sourceTicket,
            Ticket targetTicket,
            TicketRelationshipType relationshipType,
            TenantContext context) {
        TicketLink link = TicketLink.builder()
                .tenantId(context.tenantId())
                .sourceTicket(sourceTicket)
                .targetTicket(targetTicket)
                .relationshipType(relationshipType)
                .createdBy(context.userId())
                .createdByEmail(context.email())
                .build();
        TicketLink persisted = ticketLinkRepository.save(link);
        recordAudit(
                sourceTicket.getTenantId(),
                sourceTicket.getId(),
                "TICKET_LINKED",
                context,
                "Linked " + sourceTicket.getTicketNumber() + " (" + relationshipType + ") -> "
                        + targetTicket.getTicketNumber()
        );
        recordAudit(
                targetTicket.getTenantId(),
                targetTicket.getId(),
                "TICKET_REFERENCED",
                context,
                sourceTicket.getTicketNumber() + " reported as " + relationshipType + " referencing this ticket"
        );
        return persisted != null ? persisted : link;
    }

    private void recordAudit(
            UUID tenantId, UUID ticketId, String action, TenantContext context, String details) {
        auditLogRepository.save(TicketAuditLog.builder()
                .tenantId(tenantId)
                .ticketId(ticketId)
                .action(action)
                .actorId(context.userId())
                .actorEmail(context.email())
                .details(details)
                .build());
    }

    private void enforceStatusUpdateAccess(Ticket ticket, TenantContext context) {
        if (context.hasPermission("TICKET_READ_ALL")) {
            return;
        }
        boolean isAssignee = ticket.getAssignedTo() != null && context.userId().equals(ticket.getAssignedTo());
        if (context.hasPermission("TICKET_READ_ASSIGNED") && isAssignee) {
            return;
        }
        throw new AccessDeniedException("You can only update tickets assigned to you");
    }

    private boolean canViewInternalNotes(TenantContext context) {
        return context.hasPermission("TICKET_READ_ALL") || context.hasPermission("TICKET_READ_ASSIGNED");
    }

    private void validateTicketIsNotClosed(Ticket ticket) {
        if (ticket.getStatus() == TicketStatus.CLOSED) {
            throw new TicketClosedException(
                    "This ticket is permanently closed and cannot be modified or reopened.");
        }
    }

    private void requireUserContext(TenantContext context) {
        if (context == null || context.tenantId() == null || context.userId() == null) {
            throw new AccessDeniedException("Authenticated tenant context is required");
        }
    }

    private String generateTicketNumber() {
        return "TKT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }
}
