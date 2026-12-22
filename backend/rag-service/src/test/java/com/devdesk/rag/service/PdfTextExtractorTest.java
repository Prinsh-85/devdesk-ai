package com.devdesk.rag.service;

import com.devdesk.rag.dto.ExtractedPage;
import com.devdesk.rag.exception.DocumentExtractionException;
import com.devdesk.rag.exception.EmptyDocumentException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfTextExtractorTest {

    private final PdfTextExtractor extractor = new PdfTextExtractor();

    @Test
    void extract_extractsTextPageByPageWithPageNumbers() throws IOException {
        byte[] pdfBytes = createPdf(List.of(
                "DevDesk AI architecture overview on page one.",
                "RAG ingestion and chunking pipeline on page two."
        ));

        List<ExtractedPage> pages = extractor.extract(pdfBytes);

        assertThat(pages).hasSize(2);
        assertThat(pages.get(0).pageNumber()).isEqualTo(1);
        assertThat(pages.get(0).text()).contains("DevDesk AI architecture overview on page one.");
        assertThat(pages.get(1).pageNumber()).isEqualTo(2);
        assertThat(pages.get(1).text()).contains("RAG ingestion and chunking pipeline on page two.");
    }

    @Test
    void extract_throwsEmptyDocumentException_whenPdfHasBlankPagesOnly() throws IOException {
        byte[] blankPdf = createPdf(List.of(""));

        assertThatThrownBy(() -> extractor.extract(blankPdf))
                .isInstanceOf(EmptyDocumentException.class)
                .hasMessageContaining("no extractable text");
    }

    @Test
    void extract_throwsEmptyDocumentException_whenContentIsEmpty() {
        assertThatThrownBy(() -> extractor.extract(new byte[0]))
                .isInstanceOf(EmptyDocumentException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void extract_throwsDocumentExtractionException_whenPdfBytesAreCorrupt() {
        byte[] invalidBytes = "not-a-pdf-file".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> extractor.extract(invalidBytes))
                .isInstanceOf(DocumentExtractionException.class)
                .hasMessageContaining("Failed to extract text from PDF");
    }

    private byte[] createPdf(List<String> pageTexts) throws IOException {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            for (String text : pageTexts) {
                PDPage page = new PDPage();
                document.addPage(page);
                if (!text.isEmpty()) {
                    try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                        stream.beginText();
                        stream.setFont(font, 12);
                        stream.newLineAtOffset(50, 700);
                        stream.showText(text);
                        stream.endText();
                    }
                }
            }

            document.save(out);
            return out.toByteArray();
        }
    }
}
