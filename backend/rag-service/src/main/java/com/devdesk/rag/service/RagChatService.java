package com.devdesk.rag.service;

import com.devdesk.rag.config.RagChatProperties;
import com.devdesk.rag.dto.ChatAnswerResponse;
import com.devdesk.rag.dto.ChatMessageResponse;
import com.devdesk.rag.dto.ChatRequest;
import com.devdesk.rag.dto.ChatSessionDetailResponse;
import com.devdesk.rag.dto.ChatSessionSummaryResponse;
import com.devdesk.rag.dto.CitationResponse;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrates grounded RAG question answering: similarity retrieval from pgvector,
 * conversation history loading, Groq LLM generation, source citation mapping, and persistence.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagChatService {

    private static final int MAX_SESSION_TITLE_LENGTH = 120;

    private static final String SYSTEM_PROMPT = """
            You are DevDesk AI, an enterprise knowledge base and technical support assistant.
            Answer the employee's question strictly using the provided company document excerpts below.
            Follow these rules:
            1. Only state facts directly supported by the provided document excerpts.
            2. Cite supporting sources inline using [originalFileName, Page pageNumber] when pageNumber is available.
            3. If the provided excerpts do not contain enough information to answer completely, clearly state what is missing instead of guessing or inventing policies.
            4. Keep your answer clear, structured, and concise.
            """;

    private final VectorStoreService vectorStoreService;
    private final ChatModel chatModel;
    private final ChatSessionRepository chatSessionRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final RagChatProperties chatProperties;

    /**
     * Answers a user question using tenant- and role-filtered pgvector context and persists the turn.
     */
    @Transactional
    public ChatAnswerResponse ask(ChatRequest request, TenantContext context) {
        requireUserContext(context);
        if (request == null || !StringUtils.hasText(request.question())) {
            throw new InvalidChatRequestException("Question must not be blank");
        }

        String question = request.question().trim();
        ChatSession session;
        List<ChatMessage> priorMessages;

        if (request.sessionId() != null) {
            session = chatSessionRepository
                    .findByIdAndTenantIdAndUserId(request.sessionId(), context.tenantId(), context.userId())
                    .orElseThrow(() -> new ChatSessionNotFoundException(request.sessionId()));
            priorMessages = chatMessageRepository.findBySessionIdOrderByCreatedAtAsc(session.getId());
        } else {
            session = chatSessionRepository.save(ChatSession.builder()
                    .tenantId(context.tenantId())
                    .userId(context.userId())
                    .title(buildSessionTitle(question))
                    .build());
            priorMessages = List.of();
        }

        List<SimilarChunkResponse> retrievedChunks =
                vectorStoreService.similaritySearch(context, question, request.topK(), request.documentId());

        String answer;
        String modelName = null;
        List<ChatCitation> citations = List.of();
        boolean grounded = !retrievedChunks.isEmpty();

        if (!grounded) {
            log.info("No matching document chunks found for sessionId='{}'; returning fallback response",
                    session.getId());
            answer = chatProperties.getNoContextResponse();
        } else {
            List<Message> promptMessages = buildPromptMessages(priorMessages, retrievedChunks, question);
            ChatResponse llmResponse = invokeChatModel(promptMessages, session.getId());
            answer = extractAnswerText(llmResponse);
            modelName = resolveModelName(llmResponse);
            citations = buildCitations(retrievedChunks);
        }

        chatMessageRepository.save(ChatMessage.builder()
                .session(session)
                .role(ChatRole.USER)
                .content(question)
                .build());

        ChatMessage assistantMessage = chatMessageRepository.save(ChatMessage.builder()
                .session(session)
                .role(ChatRole.ASSISTANT)
                .content(answer)
                .model(modelName)
                .citations(new ArrayList<>(citations))
                .build());

        session.setUpdatedAt(Instant.now());
        chatSessionRepository.save(session);

        log.info("Completed RAG chat turn sessionId='{}', messageId='{}', grounded={}, citations={}",
                session.getId(), assistantMessage.getId(), grounded, citations.size());

        return new ChatAnswerResponse(
                session.getId(),
                assistantMessage.getId(),
                question,
                answer,
                modelName,
                grounded,
                citations.stream().map(this::toCitationResponse).toList(),
                assistantMessage.getCreatedAt()
        );
    }

    /**
     * Lists persisted chat sessions owned by the caller within their tenant.
     */
    @Transactional(readOnly = true)
    public List<ChatSessionSummaryResponse> getSessions(TenantContext context) {
        requireUserContext(context);
        return chatSessionRepository
                .findAllByTenantIdAndUserIdOrderByUpdatedAtDesc(context.tenantId(), context.userId())
                .stream()
                .map(session -> new ChatSessionSummaryResponse(
                        session.getId(),
                        session.getTitle(),
                        session.getCreatedAt(),
                        session.getUpdatedAt()))
                .toList();
    }

    /**
     * Retrieves a single chat session owned by the caller along with its conversation history.
     */
    @Transactional(readOnly = true)
    public ChatSessionDetailResponse getSession(UUID sessionId, TenantContext context) {
        requireUserContext(context);
        ChatSession session = chatSessionRepository
                .findByIdAndTenantIdAndUserId(sessionId, context.tenantId(), context.userId())
                .orElseThrow(() -> new ChatSessionNotFoundException(sessionId));

        List<ChatMessageResponse> messages = chatMessageRepository
                .findBySessionIdOrderByCreatedAtAsc(sessionId).stream()
                .map(this::toMessageResponse)
                .toList();

        return new ChatSessionDetailResponse(
                session.getId(),
                session.getTitle(),
                messages,
                session.getCreatedAt(),
                session.getUpdatedAt()
        );
    }

    /**
     * Deletes a chat session owned by the caller and all its persisted messages and citations.
     */
    @Transactional
    public void deleteSession(UUID sessionId, TenantContext context) {
        requireUserContext(context);
        ChatSession session = chatSessionRepository
                .findByIdAndTenantIdAndUserId(sessionId, context.tenantId(), context.userId())
                .orElseThrow(() -> new ChatSessionNotFoundException(sessionId));
        chatSessionRepository.delete(session);
        log.info("Deleted chat sessionId='{}' for tenantId='{}'", sessionId, context.tenantId());
    }

    /**
     * Records user feedback rating (1 = helpful, -1 = not helpful) on an assistant message owned by the caller.
     */
    @Transactional
    public ChatMessageResponse submitFeedback(UUID messageId, Integer feedback, TenantContext context) {
        requireUserContext(context);
        if (feedback == null || (feedback != 1 && feedback != -1)) {
            throw new InvalidChatRequestException("Feedback must be 1 (helpful) or -1 (not helpful)");
        }

        ChatMessage message = chatMessageRepository
                .findByIdAndSessionTenantIdAndSessionUserId(messageId, context.tenantId(), context.userId())
                .orElseThrow(() -> new ChatMessageNotFoundException(messageId));

        if (message.getRole() != ChatRole.ASSISTANT) {
            throw new InvalidChatRequestException("Feedback can only be submitted on assistant messages");
        }

        message.setFeedback(feedback);
        ChatMessage saved = chatMessageRepository.save(message);
        return toMessageResponse(saved);
    }

    private void requireUserContext(TenantContext context) {
        if (context == null || context.tenantId() == null || context.userId() == null) {
            throw new AccessDeniedException("Authenticated tenant user context is required");
        }
    }

    private ChatResponse invokeChatModel(List<Message> promptMessages, UUID sessionId) {
        try {
            return chatModel.call(new Prompt(promptMessages));
        } catch (RuntimeException ex) {
            log.error("LLM generation failed for sessionId='{}'", sessionId, ex);
            throw new ChatGenerationException("Failed to generate AI response from LLM provider", ex);
        }
    }

    private String extractAnswerText(ChatResponse response) {
        if (response == null
                || response.getResult() == null
                || response.getResult().getOutput() == null
                || !StringUtils.hasText(response.getResult().getOutput().getText())) {
            throw new ChatGenerationException("LLM provider returned an empty response");
        }
        return response.getResult().getOutput().getText().trim();
    }

    private String resolveModelName(ChatResponse response) {
        if (response.getMetadata() != null && StringUtils.hasText(response.getMetadata().getModel())) {
            return response.getMetadata().getModel();
        }
        if (chatModel.getOptions() != null && StringUtils.hasText(chatModel.getOptions().getModel())) {
            return chatModel.getOptions().getModel();
        }
        return chatProperties.getDefaultModel();
    }

    private List<Message> buildPromptMessages(
            List<ChatMessage> priorMessages,
            List<SimilarChunkResponse> retrievedChunks,
            String question) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(SYSTEM_PROMPT));

        int maxHistory = chatProperties.getMaxHistoryMessages();
        if (maxHistory > 0 && !priorMessages.isEmpty()) {
            int startIndex = Math.max(0, priorMessages.size() - maxHistory);
            for (ChatMessage historical : priorMessages.subList(startIndex, priorMessages.size())) {
                if (historical.getRole() == ChatRole.USER) {
                    messages.add(new UserMessage(historical.getContent()));
                } else if (historical.getRole() == ChatRole.ASSISTANT) {
                    messages.add(new AssistantMessage(historical.getContent()));
                }
            }
        }

        messages.add(new UserMessage(formatGroundedUserPrompt(retrievedChunks, question)));
        return messages;
    }

    private String formatGroundedUserPrompt(List<SimilarChunkResponse> chunks, String question) {
        StringBuilder sb = new StringBuilder("Company Document Context:\n");
        for (int i = 0; i < chunks.size(); i++) {
            SimilarChunkResponse chunk = chunks.get(i);
            String fileName = StringUtils.hasText(chunk.originalFileName()) ? chunk.originalFileName() : "unknown";
            String page = chunk.pageNumber() != null ? "Page " + chunk.pageNumber() : "Page N/A";
            sb.append("[Source ").append(i + 1).append(": ")
                    .append(fileName).append(", ").append(page).append("]\n")
                    .append(chunk.content() != null ? chunk.content().trim() : "")
                    .append("\n\n");
        }
        sb.append("Question: ").append(question);
        return sb.toString();
    }

    private List<ChatCitation> buildCitations(List<SimilarChunkResponse> chunks) {
        int maxExcerpt = chatProperties.getCitationExcerptLength();
        return chunks.stream()
                .map(chunk -> ChatCitation.builder()
                        .documentId(chunk.documentId())
                        .originalFileName(chunk.originalFileName())
                        .pageNumber(chunk.pageNumber())
                        .chunkIndex(chunk.chunkIndex())
                        .score(chunk.score())
                        .excerpt(truncateExcerpt(chunk.content(), maxExcerpt))
                        .build())
                .toList();
    }

    private String truncateExcerpt(String content, int maxLength) {
        if (!StringUtils.hasText(content)) {
            return "";
        }
        String normalized = content.trim().replaceAll("\\s+", " ");
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        return normalized.substring(0, maxLength - 3) + "...";
    }

    private String buildSessionTitle(String question) {
        String normalized = question.replaceAll("\\s+", " ").trim();
        if (normalized.length() <= MAX_SESSION_TITLE_LENGTH) {
            return normalized;
        }
        return normalized.substring(0, MAX_SESSION_TITLE_LENGTH - 3) + "...";
    }

    private ChatMessageResponse toMessageResponse(ChatMessage message) {
        List<CitationResponse> citationResponses = message.getCitations() == null
                ? List.of()
                : message.getCitations().stream().map(this::toCitationResponse).toList();
        return new ChatMessageResponse(
                message.getId(),
                message.getRole(),
                message.getContent(),
                message.getModel(),
                message.getFeedback(),
                citationResponses,
                message.getCreatedAt()
        );
    }

    private CitationResponse toCitationResponse(ChatCitation citation) {
        return new CitationResponse(
                citation.getDocumentId(),
                citation.getOriginalFileName(),
                citation.getPageNumber(),
                citation.getChunkIndex(),
                citation.getScore(),
                citation.getExcerpt()
        );
    }
}
