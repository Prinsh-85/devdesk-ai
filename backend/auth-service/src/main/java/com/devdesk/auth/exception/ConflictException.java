package com.devdesk.auth.exception;

/**
 * Thrown when an operation violates uniqueness or RBAC/lockout integrity invariants (HTTP 409).
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
