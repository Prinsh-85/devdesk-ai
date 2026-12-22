package com.devdesk.rag.exception;

import java.util.UUID;

/**
 * Thrown when a requested chat session does not exist.
 */
public class ChatSessionNotFoundException extends RuntimeException {

    public ChatSessionNotFoundException(UUID sessionId) {
        super("Chat session not found for id: " + sessionId);
    }
}
