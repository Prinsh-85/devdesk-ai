package com.devdesk.rag.service;

import com.devdesk.rag.dto.ExtractedPage;
import com.devdesk.rag.exception.DocumentExtractionException;
import com.devdesk.rag.exception.EmptyDocumentException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Extracts text page-by-page from PDF documents using Apache PDFBox.
 */
@Component
public class PdfTextExtractor implements DocumentTextExtractor {

    @Override
    public String supportedExtension() {
        return "pdf";
    }

    @Override
    public String expectedContentType() {
        return "application/pdf";
    }

    @Override
    public List<ExtractedPage> extract(byte[] content) {
        if (content == null || content.length == 0) {
            throw new EmptyDocumentException("PDF document content must not be empty");
        }

        try (PDDocument document = Loader.loadPDF(content)) {
            int totalPages = document.getNumberOfPages();
            if (totalPages == 0) {
                throw new EmptyDocumentException("PDF document contains no pages");
            }

            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);

            List<ExtractedPage> pages = new ArrayList<>();
            for (int pageNumber = 1; pageNumber <= totalPages; pageNumber++) {
                stripper.setStartPage(pageNumber);
                stripper.setEndPage(pageNumber);
                String text = normalizeText(stripper.getText(document));
                if (StringUtils.hasText(text)) {
                    pages.add(new ExtractedPage(pageNumber, text));
                }
            }

            if (pages.isEmpty()) {
                throw new EmptyDocumentException("PDF document contains no extractable text");
            }
            return pages;
        } catch (EmptyDocumentException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new DocumentExtractionException("Failed to extract text from PDF document", e);
        }
    }

    private String normalizeText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\r\n", "\n")
                .replace('\r', '\n')
                .trim();
    }
}
