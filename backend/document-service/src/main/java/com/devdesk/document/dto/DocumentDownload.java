package com.devdesk.document.dto;

import org.springframework.core.io.Resource;

/**
 * Container for a downloadable document stream and its associated metadata.
 */
public record DocumentDownload(
        String originalFileName,
        String contentType,
        Long fileSize,
        Resource resource
) {
}
