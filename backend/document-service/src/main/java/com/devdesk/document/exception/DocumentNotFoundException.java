package com.devdesk.document.exception;

/**
 * Thrown when a requested document or its stored object cannot be found.
 */
public class DocumentNotFoundException extends RuntimeException {

    public DocumentNotFoundException(String message) {
        super(message);
    }
}
