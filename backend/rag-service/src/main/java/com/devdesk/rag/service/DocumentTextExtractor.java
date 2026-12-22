package com.devdesk.rag.service;

import com.devdesk.rag.dto.ExtractedPage;

import java.util.List;

/**
 * Strategy interface for extracting page-scoped text from a specific document format.
 */
public interface DocumentTextExtractor {

    /**
     * Returns the lowercase file extension handled by this extractor (e.g. "pdf" or "docx").
     */
    String supportedExtension();

    /**
     * Returns the canonical MIME type expected for the supported file extension.
     */
    String expectedContentType();

    /**
     * Extracts non-empty pages of text from the raw document bytes.
     */
    List<ExtractedPage> extract(byte[] content);
}
