package com.devdesk.rag.exception;

/**
 * Thrown when a similarity search query or topK parameter is invalid.
 */
public class InvalidSearchQueryException extends RuntimeException {

    public InvalidSearchQueryException(String message) {
        super(message);
    }
}
