package com.devdesk.rag.exception;

/**
 * Thrown when a document has no uploaded bytes or no extractable text content.
 */
public class EmptyDocumentException extends RuntimeException {

    public EmptyDocumentException(String message) {
        super(message);
    }
}
