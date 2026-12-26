package com.devdesk.rag.controller;

import com.devdesk.rag.dto.ChatAnswerResponse;
import com.devdesk.rag.dto.ChatMessageResponse;
import com.devdesk.rag.dto.ChatSessionDetailResponse;
import com.devdesk.rag.dto.ChatSessionSummaryResponse;
import com.devdesk.rag.dto.CitationResponse;
import com.devdesk.rag.entity.ChatRole;
import com.devdesk.rag.exception.ChatGenerationException;
import com.devdesk.rag.exception.ChatSessionNotFoundException;
import com.devdesk.rag.exception.GlobalExceptionHandler;
import com.devdesk.rag.security.TenantContext;
import com.devdesk.rag.service.RagChatService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class RagChatControllerTest {

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private RagChatService ragChatService;

    private MockMvc mockMvc;
    private JwtAuthenticationToken authPrincipal;

    @BeforeEach
    void setUp() {
        RagChatController controller = new RagChatController(ragChatService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject(USER_ID.toString())
                .claim(TenantContext.CLAIM_TENANT_ID, TENANT_ID.toString())
                .claim(TenantContext.CLAIM_ROLES, List.of("EMPLOYEE"))
                .claim(TenantContext.CLAIM_PERMISSIONS, List.of("RAG_CHAT"))
                .claim(TenantContext.CLAIM_TOKEN_VERSION, 1L)
                .build();
        authPrincipal = new JwtAuthenticationToken(jwt, TenantContext.extractAuthorities(jwt));
    }

    @Test
    void ask_returnsGroundedAnswerAndCitations() throws Exception {
        UUID sessionId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();

        ChatAnswerResponse answer = new ChatAnswerResponse(
                sessionId,
                messageId,
                "How do I request access?",
                "Use the DevOps access portal [access.pdf, Page 4].",
                "llama-3.3-70b-versatile",
                true,
                List.of(new CitationResponse(docId, "access.pdf", 4, 0, 0.93, "Use the DevOps access portal.")),
                Instant.now()
        );
        when(ragChatService.ask(any(), any(TenantContext.class))).thenReturn(answer);

        String payload = """
                {
                  "question": "How do I request access?",
                  "topK": 5
                }
                """;

        mockMvc.perform(post("/api/rag/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .principal(authPrincipal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(sessionId.toString()))
                .andExpect(jsonPath("$.messageId").value(messageId.toString()))
                .andExpect(jsonPath("$.model").value("llama-3.3-70b-versatile"))
                .andExpect(jsonPath("$.grounded").value(true))
                .andExpect(jsonPath("$.citations[0].originalFileName").value("access.pdf"))
                .andExpect(jsonPath("$.citations[0].pageNumber").value(4));
    }

    @Test
    void ask_returnsBadRequest_whenQuestionBlank() throws Exception {
        String payload = """
                {
                  "question": "   "
                }
                """;

        mockMvc.perform(post("/api/rag/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .principal(authPrincipal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void ask_returnsNotFound_whenSessionMissing() throws Exception {
        UUID missingId = UUID.randomUUID();
        when(ragChatService.ask(any(), any(TenantContext.class)))
                .thenThrow(new ChatSessionNotFoundException(missingId));

        String payload = """
                {
                  "question": "Follow up?",
                  "sessionId": "%s"
                }
                """.formatted(missingId);

        mockMvc.perform(post("/api/rag/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .principal(authPrincipal))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void ask_returnsBadGateway_whenLlmFails() throws Exception {
        when(ragChatService.ask(any(), any(TenantContext.class)))
                .thenThrow(new ChatGenerationException("Failed to generate AI response from LLM provider"));

        String payload = """
                {
                  "question": "How do I request access?"
                }
                """;

        mockMvc.perform(post("/api/rag/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .principal(authPrincipal))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    void getSessions_returnsSessionList() throws Exception {
        UUID sessionId = UUID.randomUUID();
        when(ragChatService.getSessions(any(TenantContext.class))).thenReturn(List.of(
                new ChatSessionSummaryResponse(sessionId, "Access request", Instant.now(), Instant.now())));

        mockMvc.perform(get("/api/rag/chat/sessions").principal(authPrincipal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(sessionId.toString()))
                .andExpect(jsonPath("$[0].title").value("Access request"));
    }

    @Test
    void getSession_returnsSessionDetail() throws Exception {
        UUID sessionId = UUID.randomUUID();
        UUID msgId = UUID.randomUUID();
        when(ragChatService.getSession(eq(sessionId), any(TenantContext.class))).thenReturn(new ChatSessionDetailResponse(
                sessionId,
                "Access request",
                List.of(new ChatMessageResponse(
                        msgId, ChatRole.ASSISTANT, "Submit portal form.", "llama-3.3-70b-versatile", null, List.of(), Instant.now())),
                Instant.now(),
                Instant.now()
        ));

        mockMvc.perform(get("/api/rag/chat/sessions/{sessionId}", sessionId).principal(authPrincipal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(sessionId.toString()))
                .andExpect(jsonPath("$.messages[0].role").value("ASSISTANT"));
    }

    @Test
    void deleteSession_returnsNoContent() throws Exception {
        UUID sessionId = UUID.randomUUID();
        doNothing().when(ragChatService).deleteSession(eq(sessionId), any(TenantContext.class));

        mockMvc.perform(delete("/api/rag/chat/sessions/{sessionId}", sessionId).principal(authPrincipal))
                .andExpect(status().isNoContent());
    }

    @Test
    void submitFeedback_returnsUpdatedMessageOrBadRequestForInvalidRating() throws Exception {
        UUID messageId = UUID.randomUUID();
        when(ragChatService.submitFeedback(eq(messageId), eq(1), any(TenantContext.class)))
                .thenReturn(new ChatMessageResponse(
                        messageId, ChatRole.ASSISTANT, "Answer", "llama-3.3-70b-versatile", 1, List.of(), Instant.now()));

        mockMvc.perform(patch("/api/rag/chat/messages/{messageId}/feedback", messageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"feedback\": 1}")
                        .principal(authPrincipal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.feedback").value(1));

        mockMvc.perform(patch("/api/rag/chat/messages/{messageId}/feedback", messageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"feedback\": 0}")
                        .principal(authPrincipal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }
}
