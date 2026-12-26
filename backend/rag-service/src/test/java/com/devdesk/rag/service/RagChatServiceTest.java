package com.devdesk.rag.service;

import com.devdesk.rag.config.RagChatProperties;
import com.devdesk.rag.dto.ChatAnswerResponse;
import com.devdesk.rag.dto.ChatMessageResponse;
import com.devdesk.rag.dto.ChatRequest;
import com.devdesk.rag.dto.ChatSessionDetailResponse;
import com.devdesk.rag.dto.SimilarChunkResponse;
import com.devdesk.rag.entity.ChatCitation;
import com.devdesk.rag.entity.ChatMessage;
import com.devdesk.rag.entity.ChatRole;
import com.devdesk.rag.entity.ChatSession;
import com.devdesk.rag.exception.ChatGenerationException;
import com.devdesk.rag.exception.ChatMessageNotFoundException;
import com.devdesk.rag.exception.ChatSessionNotFoundException;
import com.devdesk.rag.exception.InvalidChatRequestException;
import com.devdesk.rag.repository.ChatMessageRepository;
import com.devdesk.rag.repository.ChatSessionRepository;
import com.devdesk.rag.security.TenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RagChatServiceTest {

    private static final UUID TENANT_A = UUID.randomUUID();
    private static final UUID USER_A = UUID.randomUUID();
    private static final TenantContext EMPLOYEE_A = new TenantContext(
            USER_A, TENANT_A, "acme", "TENANT",
            Set.of("EMPLOYEE"), Set.of("RAG_CHAT", "RAG_SEARCH"), 1L);

    @Mock
    private VectorStoreService vectorStoreService;

    @Mock
    private ChatModel chatModel;

    @Mock
    private ChatSessionRepository chatSessionRepository;

    @Mock
    private ChatMessageRepository chatMessageRepository;

    private RagChatProperties properties;
    private RagChatService service;

    @BeforeEach
    void setUp() {
        properties = new RagChatProperties();
        properties.setMaxHistoryMessages(10);
        properties.setCitationExcerptLength(300);
        properties.setDefaultModel("llama-3.3-70b-versatile");
        service = new RagChatService(
                vectorStoreService, chatModel, chatSessionRepository, chatMessageRepository, properties);
    }

    @Test
    void ask_createsNewTenantAndUserScopedSessionAndReturnsGroundedAnswerWithCitations() {
        UUID docId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        Instant now = Instant.now();

        when(chatSessionRepository.save(any(ChatSession.class))).thenAnswer(inv -> {
            ChatSession s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(sessionId);
                s.setCreatedAt(now);
            }
            s.setUpdatedAt(now);
            return s;
        });
        when(chatMessageRepository.save(any(ChatMessage.class))).thenAnswer(inv -> {
            ChatMessage m = inv.getArgument(0);
            if (m.getId() == null) {
                m.setId(UUID.randomUUID());
            }
            if (m.getCreatedAt() == null) {
                m.setCreatedAt(now);
            }
            return m;
        });

        List<SimilarChunkResponse> chunks = List.of(
                new SimilarChunkResponse("vec-1", docId, "access.pdf", 4, 0,
                        "Submit your employee ID in the portal and wait for DevOps approval.", 0.92, Map.of()),
                new SimilarChunkResponse("vec-2", docId, "access.pdf", 5, 1,
                        "Staging VPN requires MFA enrollment.", 0.84, Map.of())
        );
        when(vectorStoreService.similaritySearch(EMPLOYEE_A, "How do I access staging?", 3, docId))
                .thenReturn(chunks);

        ChatResponse aiResponse = new ChatResponse(
                List.of(new Generation(new AssistantMessage("Submit your employee ID in the portal [access.pdf, Page 4]."))),
                ChatResponseMetadata.builder().model("llama-3.3-70b-versatile").build()
        );
        when(chatModel.call(any(Prompt.class))).thenReturn(aiResponse);

        ChatAnswerResponse result = service.ask(
                new ChatRequest("  How do I access staging?  ", null, 3, docId), EMPLOYEE_A);

        assertThat(result.sessionId()).isEqualTo(sessionId);
        assertThat(result.question()).isEqualTo("How do I access staging?");
        assertThat(result.answer()).contains("Submit your employee ID");
        assertThat(result.model()).isEqualTo("llama-3.3-70b-versatile");
        assertThat(result.grounded()).isTrue();
        assertThat(result.citations()).hasSize(2);

        ArgumentCaptor<ChatSession> sessionCaptor = ArgumentCaptor.forClass(ChatSession.class);
        verify(chatSessionRepository, org.mockito.Mockito.atLeastOnce()).save(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().getTenantId()).isEqualTo(TENANT_A);
        assertThat(sessionCaptor.getValue().getUserId()).isEqualTo(USER_A);

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        List<Message> sentMessages = promptCaptor.getValue().getInstructions();
        assertThat(sentMessages).hasSize(2);
        assertThat(sentMessages.get(0).getMessageType()).isEqualTo(MessageType.SYSTEM);
        assertThat(sentMessages.get(1).getText())
                .contains("[Source 1: access.pdf, Page 4]")
                .contains("Question: How do I access staging?");
    }

    @Test
    void ask_continuesExistingOwnedSessionWithBoundedHistory() {
        properties.setMaxHistoryMessages(2);
        UUID sessionId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        Instant now = Instant.now();

        ChatSession session = ChatSession.builder()
                .id(sessionId)
                .tenantId(TENANT_A)
                .userId(USER_A)
                .title("Leave Policy")
                .createdAt(now)
                .updatedAt(now)
                .build();

        List<ChatMessage> history = List.of(
                ChatMessage.builder().role(ChatRole.USER).content("Old question 1").build(),
                ChatMessage.builder().role(ChatRole.ASSISTANT).content("Old answer 1").build(),
                ChatMessage.builder().role(ChatRole.USER).content("Recent question").build(),
                ChatMessage.builder().role(ChatRole.ASSISTANT).content("Recent answer").build()
        );

        when(chatSessionRepository.findByIdAndTenantIdAndUserId(sessionId, TENANT_A, USER_A))
                .thenReturn(Optional.of(session));
        when(chatMessageRepository.findBySessionIdOrderByCreatedAtAsc(sessionId)).thenReturn(history);
        when(chatSessionRepository.save(any(ChatSession.class))).thenAnswer(inv -> inv.getArgument(0));
        when(chatMessageRepository.save(any(ChatMessage.class))).thenAnswer(inv -> {
            ChatMessage m = inv.getArgument(0);
            m.setId(UUID.randomUUID());
            m.setCreatedAt(now);
            return m;
        });

        when(vectorStoreService.similaritySearch(EMPLOYEE_A, "Can I carry forward leave?", null, null))
                .thenReturn(List.of(new SimilarChunkResponse(
                        "vec-1", docId, "leave.pdf", 2, 0, "Up to 5 days can be carried forward.", 0.91, Map.of())));
        when(chatModel.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage("You can carry forward up to 5 days [leave.pdf, Page 2].")))));

        ChatAnswerResponse result = service.ask(
                new ChatRequest("Can I carry forward leave?", sessionId, null, null), EMPLOYEE_A);

        assertThat(result.sessionId()).isEqualTo(sessionId);
        assertThat(result.model()).isEqualTo("llama-3.3-70b-versatile");

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        List<Message> sentMessages = promptCaptor.getValue().getInstructions();
        assertThat(sentMessages).hasSize(4);
        assertThat(sentMessages.get(1).getText()).isEqualTo("Recent question");
        assertThat(sentMessages.get(2).getText()).isEqualTo("Recent answer");
    }

    @Test
    void ask_returnsFallbackWithoutCallingLlm_whenNoChunksMatch() {
        UUID sessionId = UUID.randomUUID();
        when(chatSessionRepository.save(any(ChatSession.class))).thenAnswer(inv -> {
            ChatSession s = inv.getArgument(0);
            s.setId(sessionId);
            return s;
        });
        when(chatMessageRepository.save(any(ChatMessage.class))).thenAnswer(inv -> {
            ChatMessage m = inv.getArgument(0);
            m.setId(UUID.randomUUID());
            m.setCreatedAt(Instant.now());
            return m;
        });
        when(vectorStoreService.similaritySearch(EMPLOYEE_A, "Unrelated topic", null, null)).thenReturn(List.of());

        ChatAnswerResponse response = service.ask(new ChatRequest("Unrelated topic", null, null, null), EMPLOYEE_A);

        assertThat(response.grounded()).isFalse();
        assertThat(response.citations()).isEmpty();
        assertThat(response.model()).isNull();
        assertThat(response.answer()).isEqualTo(properties.getNoContextResponse());
        verifyNoInteractions(chatModel);
    }

    @Test
    void ask_throwsInvalidChatRequestException_whenQuestionBlank() {
        assertThatThrownBy(() -> service.ask(new ChatRequest("   ", null, null, null), EMPLOYEE_A))
                .isInstanceOf(InvalidChatRequestException.class);
        verifyNoInteractions(vectorStoreService, chatModel);
    }

    @Test
    void ask_throwsChatSessionNotFoundException_whenSessionNotOwnedOrMissing() {
        UUID missingId = UUID.randomUUID();
        when(chatSessionRepository.findByIdAndTenantIdAndUserId(missingId, TENANT_A, USER_A))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.ask(new ChatRequest("Hello?", missingId, null, null), EMPLOYEE_A))
                .isInstanceOf(ChatSessionNotFoundException.class);
        verifyNoInteractions(vectorStoreService, chatModel);
    }

    @Test
    void ask_throwsChatGenerationException_whenChatModelFails() {
        UUID sessionId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        when(chatSessionRepository.save(any(ChatSession.class))).thenAnswer(inv -> {
            ChatSession s = inv.getArgument(0);
            s.setId(sessionId);
            return s;
        });
        when(vectorStoreService.similaritySearch(EMPLOYEE_A, "VPN setup?", null, null))
                .thenReturn(List.of(new SimilarChunkResponse("v1", docId, "vpn.pdf", 1, 0, "Install WireGuard.", 0.9, Map.of())));
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("Groq API timeout"));

        assertThatThrownBy(() -> service.ask(new ChatRequest("VPN setup?", null, null, null), EMPLOYEE_A))
                .isInstanceOf(ChatGenerationException.class);
        verify(chatMessageRepository, never()).save(any());
    }

    @Test
    void ask_throwsChatGenerationException_whenChatModelReturnsBlankText() {
        UUID sessionId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        when(chatSessionRepository.save(any(ChatSession.class))).thenAnswer(inv -> {
            ChatSession s = inv.getArgument(0);
            s.setId(sessionId);
            return s;
        });
        when(vectorStoreService.similaritySearch(EMPLOYEE_A, "VPN setup?", null, null))
                .thenReturn(List.of(new SimilarChunkResponse("v1", docId, "vpn.pdf", 1, 0, "Install WireGuard.", 0.9, Map.of())));
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("   ")))));

        assertThatThrownBy(() -> service.ask(new ChatRequest("VPN setup?", null, null, null), EMPLOYEE_A))
                .isInstanceOf(ChatGenerationException.class);
        verify(chatMessageRepository, never()).save(any());
    }

    @Test
    void getSession_returnsOrderedMessagesAndCitations_whenOwned() {
        UUID sessionId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        Instant t1 = Instant.now();

        ChatSession session = ChatSession.builder()
                .id(sessionId)
                .tenantId(TENANT_A)
                .userId(USER_A)
                .title("Onboarding")
                .createdAt(t1)
                .updatedAt(t1)
                .build();
        ChatMessage userMsg = ChatMessage.builder()
                .id(UUID.randomUUID())
                .session(session)
                .role(ChatRole.USER)
                .content("How do I onboard?")
                .createdAt(t1)
                .build();
        ChatMessage assistantMsg = ChatMessage.builder()
                .id(UUID.randomUUID())
                .session(session)
                .role(ChatRole.ASSISTANT)
                .content("Read guide.docx.")
                .model("llama-3.3-70b-versatile")
                .citations(List.of(ChatCitation.builder()
                        .documentId(docId)
                        .originalFileName("guide.docx")
                        .pageNumber(1)
                        .chunkIndex(0)
                        .score(0.95)
                        .excerpt("Welcome to DevDesk.")
                        .build()))
                .createdAt(t1)
                .build();

        when(chatSessionRepository.findByIdAndTenantIdAndUserId(sessionId, TENANT_A, USER_A))
                .thenReturn(Optional.of(session));
        when(chatMessageRepository.findBySessionIdOrderByCreatedAtAsc(sessionId))
                .thenReturn(List.of(userMsg, assistantMsg));

        ChatSessionDetailResponse detail = service.getSession(sessionId, EMPLOYEE_A);

        assertThat(detail.id()).isEqualTo(sessionId);
        assertThat(detail.messages()).hasSize(2);
        assertThat(detail.messages().get(1).citations()).hasSize(1);
        assertThat(detail.messages().get(1).citations().get(0).originalFileName()).isEqualTo("guide.docx");
    }

    @Test
    void deleteSession_deletesOwnedSessionOrThrowsWhenMissing() {
        UUID sessionId = UUID.randomUUID();
        ChatSession session = ChatSession.builder().id(sessionId).tenantId(TENANT_A).userId(USER_A).title("Test").build();
        when(chatSessionRepository.findByIdAndTenantIdAndUserId(sessionId, TENANT_A, USER_A))
                .thenReturn(Optional.of(session));

        service.deleteSession(sessionId, EMPLOYEE_A);
        verify(chatSessionRepository).delete(session);

        UUID missingId = UUID.randomUUID();
        when(chatSessionRepository.findByIdAndTenantIdAndUserId(missingId, TENANT_A, USER_A))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.deleteSession(missingId, EMPLOYEE_A))
                .isInstanceOf(ChatSessionNotFoundException.class);
    }

    @Test
    void submitFeedback_updatesOwnedAssistantMessageAndValidatesInputs() {
        UUID assistantMsgId = UUID.randomUUID();
        UUID userMsgId = UUID.randomUUID();
        UUID missingMsgId = UUID.randomUUID();

        ChatMessage assistantMsg = ChatMessage.builder()
                .id(assistantMsgId)
                .role(ChatRole.ASSISTANT)
                .content("Answer")
                .build();
        ChatMessage userMsg = ChatMessage.builder()
                .id(userMsgId)
                .role(ChatRole.USER)
                .content("Question")
                .build();

        when(chatMessageRepository.findByIdAndSessionTenantIdAndSessionUserId(assistantMsgId, TENANT_A, USER_A))
                .thenReturn(Optional.of(assistantMsg));
        when(chatMessageRepository.save(assistantMsg)).thenReturn(assistantMsg);

        ChatMessageResponse updated = service.submitFeedback(assistantMsgId, 1, EMPLOYEE_A);
        assertThat(updated.feedback()).isEqualTo(1);

        assertThatThrownBy(() -> service.submitFeedback(assistantMsgId, 0, EMPLOYEE_A))
                .isInstanceOf(InvalidChatRequestException.class);

        when(chatMessageRepository.findByIdAndSessionTenantIdAndSessionUserId(userMsgId, TENANT_A, USER_A))
                .thenReturn(Optional.of(userMsg));
        assertThatThrownBy(() -> service.submitFeedback(userMsgId, 1, EMPLOYEE_A))
                .isInstanceOf(InvalidChatRequestException.class);

        when(chatMessageRepository.findByIdAndSessionTenantIdAndSessionUserId(missingMsgId, TENANT_A, USER_A))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.submitFeedback(missingMsgId, -1, EMPLOYEE_A))
                .isInstanceOf(ChatMessageNotFoundException.class);
    }
}
