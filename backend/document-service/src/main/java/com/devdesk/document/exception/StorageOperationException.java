package com.devdesk.document.exception;

/**
 * Thrown when an S3 object storage operation fails.
 */
public class StorageOperationException extends RuntimeException {

    public StorageOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}
