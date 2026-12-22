package com.devdesk.rag.exception;

/**
 * Thrown when no processed chunks exist for the requested document ID.
 */
public class DocumentChunksNotFoundException extends RuntimeException {

    public DocumentChunksNotFoundException(String message) {
        super(message);
    }
}
