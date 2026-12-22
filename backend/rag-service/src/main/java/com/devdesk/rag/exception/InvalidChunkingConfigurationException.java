package com.devdesk.rag.exception;

/**
 * Thrown when chunking configuration parameters (chunkSize or chunkOverlap) are invalid.
 */
public class InvalidChunkingConfigurationException extends RuntimeException {

    public InvalidChunkingConfigurationException(String message) {
        super(message);
    }
}
