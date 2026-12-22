package com.devdesk.rag.exception;

/**
 * Thrown when a chat request or feedback payload fails validation rules.
 */
public class InvalidChatRequestException extends RuntimeException {

    public InvalidChatRequestException(String message) {
        super(message);
    }
}
