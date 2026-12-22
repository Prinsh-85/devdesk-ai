package com.devdesk.rag.exception;

/**
 * Thrown when the configured LLM provider fails to generate a chat response.
 */
public class ChatGenerationException extends RuntimeException {

    public ChatGenerationException(String message) {
        super(message);
    }

    public ChatGenerationException(String message, Throwable cause) {
        super(message, cause);
    }
}
