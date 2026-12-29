package com.devdesk.ticket.controller;

import com.devdesk.ticket.dto.AssignTicketRequest;
import com.devdesk.ticket.dto.CreateTicketCommentRequest;
import com.devdesk.ticket.dto.CreateTicketLinkRequest;
import com.devdesk.ticket.dto.CreateTicketRequest;
import com.devdesk.ticket.dto.TicketCommentResponse;
import com.devdesk.ticket.dto.TicketDetailResponse;
import com.devdesk.ticket.dto.TicketLinkResponse;
import com.devdesk.ticket.dto.TicketResponse;
import com.devdesk.ticket.dto.UpdateTicketStatusRequest;
import com.devdesk.ticket.entity.TicketStatus;
import com.devdesk.ticket.security.TenantContext;
import com.devdesk.ticket.service.TicketService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for multi-tenant support ticket management with record-level authorization.
 */
@RestController
@RequestMapping("/api/tickets")
@RequiredArgsConstructor
public class TicketController {

    private final TicketService ticketService;

    @PostMapping
    @PreAuthorize("hasAuthority('TICKET_CREATE')")
    public ResponseEntity<TicketResponse> createTicket(
            @Valid @RequestBody CreateTicketRequest request,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.status(HttpStatus.CREATED).body(ticketService.createTicket(request, context));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('TICKET_READ_ALL', 'TICKET_READ_ASSIGNED', 'TICKET_READ_OWN')")
    public ResponseEntity<List<TicketResponse>> listTickets(
            @RequestParam(value = "status", required = false) TicketStatus status,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(ticketService.listTickets(status, context));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('TICKET_READ_ALL', 'TICKET_READ_ASSIGNED', 'TICKET_READ_OWN')")
    public ResponseEntity<TicketDetailResponse> getTicket(
            @PathVariable UUID id,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(ticketService.getTicket(id, context));
    }

    @PatchMapping("/{id}/assign")
    @PreAuthorize("hasAuthority('TICKET_ASSIGN')")
    public ResponseEntity<TicketResponse> assignTicket(
            @PathVariable UUID id,
            @Valid @RequestBody AssignTicketRequest request,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(ticketService.assignTicket(id, request, context));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('TICKET_UPDATE_STATUS')")
    public ResponseEntity<TicketResponse> updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTicketStatusRequest request,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(ticketService.updateStatus(id, request, context));
    }

    @PostMapping("/{id}/comments")
    @PreAuthorize("hasAnyAuthority('TICKET_READ_ALL', 'TICKET_READ_ASSIGNED', 'TICKET_READ_OWN')")
    public ResponseEntity<TicketCommentResponse> addComment(
            @PathVariable UUID id,
            @Valid @RequestBody CreateTicketCommentRequest request,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ticketService.addComment(id, request, context));
    }

    @PostMapping("/{id}/links")
    @PreAuthorize("hasAnyAuthority('TICKET_CREATE', 'TICKET_READ_ALL', 'TICKET_READ_ASSIGNED', 'TICKET_READ_OWN')")
    public ResponseEntity<TicketLinkResponse> linkTicket(
            @PathVariable UUID id,
            @Valid @RequestBody CreateTicketLinkRequest request,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ticketService.linkTicket(id, request, context));
    }
}
