package com.devdesk.rag.controller;

import com.devdesk.rag.dto.ChatAnswerResponse;
import com.devdesk.rag.dto.ChatFeedbackRequest;
import com.devdesk.rag.dto.ChatMessageResponse;
import com.devdesk.rag.dto.ChatRequest;
import com.devdesk.rag.dto.ChatSessionDetailResponse;
import com.devdesk.rag.dto.ChatSessionSummaryResponse;
import com.devdesk.rag.service.RagChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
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
 * REST endpoints for grounded RAG question answering, chat session history, and response feedback.
 */
@RestController
@RequestMapping("/api/rag/chat")
@RequiredArgsConstructor
public class RagChatController {

    private final RagChatService ragChatService;

    @PostMapping
    public ResponseEntity<ChatAnswerResponse> ask(@Valid @RequestBody ChatRequest request) {
        return ResponseEntity.ok(ragChatService.ask(request));
    }

    @GetMapping("/sessions")
    public ResponseEntity<List<ChatSessionSummaryResponse>> getSessions() {
        return ResponseEntity.ok(ragChatService.getSessions());
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<ChatSessionDetailResponse> getSession(@PathVariable UUID sessionId) {
        return ResponseEntity.ok(ragChatService.getSession(sessionId));
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(@PathVariable UUID sessionId) {
        ragChatService.deleteSession(sessionId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/messages/{messageId}/feedback")
    public ResponseEntity<ChatMessageResponse> submitFeedback(
            @PathVariable UUID messageId,
            @Valid @RequestBody ChatFeedbackRequest request) {
        return ResponseEntity.ok(ragChatService.submitFeedback(messageId, request.feedback()));
    }
}
