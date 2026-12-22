package com.devdesk.rag.service;

import com.devdesk.rag.config.ChunkingProperties;
import com.devdesk.rag.dto.ExtractedPage;
import com.devdesk.rag.exception.InvalidChunkingConfigurationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits extracted page text into overlapping chunks while preserving page numbers.
 */
@Component
@RequiredArgsConstructor
public class TextChunker {

    private final ChunkingProperties chunkingProperties;

    public record TextChunk(int pageNumber, int chunkIndex, String content) {
    }

    /**
     * Splits all extracted pages into sequential overlapping chunks using configured properties.
     */
    public List<TextChunk> chunk(List<ExtractedPage> pages) {
        return chunk(pages, chunkingProperties.getChunkSize(), chunkingProperties.getChunkOverlap());
    }

    /**
     * Splits all extracted pages into sequential overlapping chunks using explicit bounds.
     */
    public List<TextChunk> chunk(List<ExtractedPage> pages, int chunkSize, int chunkOverlap) {
        validateConfiguration(chunkSize, chunkOverlap);
        if (pages == null || pages.isEmpty()) {
            return List.of();
        }

        List<TextChunk> chunks = new ArrayList<>();
        int globalIndex = 0;

        for (ExtractedPage page : pages) {
            String normalized = normalizeWhitespace(page.text());
            if (!StringUtils.hasText(normalized)) {
                continue;
            }

            List<String> pageChunks = splitText(normalized, chunkSize, chunkOverlap);
            for (String chunkText : pageChunks) {
                chunks.add(new TextChunk(page.pageNumber(), globalIndex++, chunkText));
            }
        }

        return chunks;
    }

    private void validateConfiguration(int chunkSize, int chunkOverlap) {
        if (chunkSize <= 0) {
            throw new InvalidChunkingConfigurationException(
                    "chunkSize must be greater than 0, got: " + chunkSize);
        }
        if (chunkOverlap < 0 || chunkOverlap >= chunkSize) {
            throw new InvalidChunkingConfigurationException(
                    "chunkOverlap (%d) must be >= 0 and < chunkSize (%d)".formatted(chunkOverlap, chunkSize));
        }
    }

    private List<String> splitText(String text, int chunkSize, int chunkOverlap) {
        List<String> result = new ArrayList<>();
        int length = text.length();
        int start = 0;

        while (start < length) {
            int maxEnd = Math.min(start + chunkSize, length);
            int end = maxEnd;

            if (end < length) {
                int minBoundary = start + Math.max(chunkOverlap + 1, chunkSize / 2);
                int lastSpace = text.lastIndexOf(' ', end);
                if (lastSpace >= minBoundary) {
                    end = lastSpace;
                }
            }

            String segment = text.substring(start, end).trim();
            if (StringUtils.hasText(segment)) {
                result.add(segment);
            }

            if (end >= length) {
                break;
            }

            int nextStart = end - chunkOverlap;
            start = Math.max(nextStart, start + 1);
            while (start < length && Character.isWhitespace(text.charAt(start))) {
                start++;
            }
        }

        return result;
    }

    private String normalizeWhitespace(String input) {
        if (input == null) {
            return "";
        }
        return input.replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }
}
