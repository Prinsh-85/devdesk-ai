package com.devdesk.rag.exception;

/**
 * Thrown when embedding generation or pgvector storage operations fail.
 */
public class VectorStorageException extends RuntimeException {

    public VectorStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
