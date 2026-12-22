package com.devdesk.rag.exception;

/**
 * Thrown when text extraction from a PDF or DOCX document fails.
 */
public class DocumentExtractionException extends RuntimeException {

    public DocumentExtractionException(String message, Throwable cause) {
        super(message, cause);
    }
}
