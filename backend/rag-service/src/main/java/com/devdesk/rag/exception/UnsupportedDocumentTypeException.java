package com.devdesk.rag.exception;

/**
 * Thrown when a document has an unsupported file extension or MIME type.
 */
public class UnsupportedDocumentTypeException extends RuntimeException {

    public UnsupportedDocumentTypeException(String message) {
        super(message);
    }
}
