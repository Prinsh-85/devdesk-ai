package com.devdesk.document.exception;

/**
 * Thrown when an uploaded file fails type, emptiness, or filename validation.
 */
public class InvalidDocumentException extends RuntimeException {

    public InvalidDocumentException(String message) {
        super(message);
    }
}
