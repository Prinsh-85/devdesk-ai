package com.devdesk.rag.exception;

import java.util.UUID;

/**
 * Thrown when a requested chat message does not exist.
 */
public class ChatMessageNotFoundException extends RuntimeException {

    public ChatMessageNotFoundException(UUID messageId) {
        super("Chat message not found for id: " + messageId);
    }
}
