package com.devdesk.rag.controller;

import com.devdesk.rag.dto.ChatAnswerResponse;
import com.devdesk.rag.dto.ChatMessageResponse;
import com.devdesk.rag.dto.ChatRequest;
import com.devdesk.rag.dto.ChatSessionDetailResponse;
import com.devdesk.rag.dto.ChatSessionSummaryResponse;
import com.devdesk.rag.dto.ChatFeedbackRequest;
import com.devdesk.rag.security.TenantContext;
import com.devdesk.rag.service.RagChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for tenant- and user-scoped RAG question answering, chat history, and feedback.
 */
@RestController
@RequestMapping("/api/rag/chat")
@PreAuthorize("hasAuthority('RAG_CHAT')")
@RequiredArgsConstructor
public class RagChatController {

    private final RagChatService ragChatService;

    @PostMapping
    public ResponseEntity<ChatAnswerResponse> ask(
            @Valid @RequestBody ChatRequest request,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(ragChatService.ask(request, context));
    }

    @GetMapping("/sessions")
    public ResponseEntity<List<ChatSessionSummaryResponse>> getSessions(Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(ragChatService.getSessions(context));
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<ChatSessionDetailResponse> getSession(
            @PathVariable UUID sessionId,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(ragChatService.getSession(sessionId, context));
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(
            @PathVariable UUID sessionId,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        ragChatService.deleteSession(sessionId, context);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/messages/{messageId}/feedback")
    public ResponseEntity<ChatMessageResponse> submitFeedback(
            @PathVariable UUID messageId,
            @Valid @RequestBody ChatFeedbackRequest request,
            Authentication authentication) {
        TenantContext context = TenantContext.fromAuthentication(authentication);
        return ResponseEntity.ok(ragChatService.submitFeedback(messageId, request.feedback(), context));
    }
}
