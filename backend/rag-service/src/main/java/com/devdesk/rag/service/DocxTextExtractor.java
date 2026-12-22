package com.devdesk.rag.service;

import com.devdesk.rag.dto.ExtractedPage;
import com.devdesk.rag.exception.DocumentExtractionException;
import com.devdesk.rag.exception.EmptyDocumentException;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Extracts text from DOCX documents using Apache POI, tracking explicit page breaks.
 */
@Component
public class DocxTextExtractor implements DocumentTextExtractor {

    private static final String DOCX_MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    @Override
    public String supportedExtension() {
        return "docx";
    }

    @Override
    public String expectedContentType() {
        return DOCX_MIME_TYPE;
    }

    @Override
    public List<ExtractedPage> extract(byte[] content) {
        if (content == null || content.length == 0) {
            throw new EmptyDocumentException("DOCX document content must not be empty");
        }

        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(content))) {
            List<ExtractedPage> pages = new ArrayList<>();
            StringBuilder currentPageBuffer = new StringBuilder();
            int currentPage = 1;

            for (IBodyElement element : document.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    if (paragraph.isPageBreak() && StringUtils.hasText(currentPageBuffer)) {
                        pages.add(new ExtractedPage(currentPage, currentPageBuffer.toString().trim()));
                        currentPageBuffer.setLength(0);
                        currentPage++;
                    }
                    appendParagraph(currentPageBuffer, paragraph);
                } else if (element instanceof XWPFTable table) {
                    appendTable(currentPageBuffer, table);
                }
            }

            if (StringUtils.hasText(currentPageBuffer)) {
                pages.add(new ExtractedPage(currentPage, currentPageBuffer.toString().trim()));
            }

            if (pages.isEmpty()) {
                throw new EmptyDocumentException("DOCX document contains no extractable text");
            }
            return pages;
        } catch (EmptyDocumentException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new DocumentExtractionException("Failed to extract text from DOCX document", e);
        }
    }

    private void appendParagraph(StringBuilder buffer, XWPFParagraph paragraph) {
        String text = paragraph.getText();
        if (StringUtils.hasText(text)) {
            if (!buffer.isEmpty()) {
                buffer.append('\n');
            }
            buffer.append(text.trim());
        }
    }

    private void appendTable(StringBuilder buffer, XWPFTable table) {
        for (XWPFTableRow row : table.getRows()) {
            String rowText = row.getTableCells().stream()
                    .map(XWPFTableCell::getText)
                    .filter(StringUtils::hasText)
                    .map(String::trim)
                    .collect(Collectors.joining(" | "));
            if (StringUtils.hasText(rowText)) {
                if (!buffer.isEmpty()) {
                    buffer.append('\n');
                }
                buffer.append(rowText);
            }
        }
    }
}
