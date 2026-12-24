package com.devdesk.auth.exception;

/**
 * Thrown when client input fails business validation rules (HTTP 400).
 */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
