package com.devdesk.auth.exception;

/**
 * Thrown when a requested tenant-scoped entity does not exist (HTTP 404).
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
