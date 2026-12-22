package com.devdesk.rag.dto;

/**
 * Extracted text content associated with a 1-based page number.
 */
public record ExtractedPage(
        int pageNumber,
        String text
) {
}
