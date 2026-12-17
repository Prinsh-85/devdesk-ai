package com.devdesk.document.exception;

/**
 * Thrown when an uploaded file exceeds the configured maximum file size.
 */
public class DocumentTooLargeException extends RuntimeException {

    public DocumentTooLargeException(String message) {
        super(message);
    }
}
