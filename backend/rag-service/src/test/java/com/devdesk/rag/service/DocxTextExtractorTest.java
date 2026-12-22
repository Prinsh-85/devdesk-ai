package com.devdesk.rag.service;

import com.devdesk.rag.dto.ExtractedPage;
import com.devdesk.rag.exception.DocumentExtractionException;
import com.devdesk.rag.exception.EmptyDocumentException;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocxTextExtractorTest {

    private final DocxTextExtractor extractor = new DocxTextExtractor();

    @Test
    void extract_extractsParagraphsTablesAndPageBreaks() throws IOException {
        byte[] docxBytes;
        try (XWPFDocument doc = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFParagraph p1 = doc.createParagraph();
            p1.createRun().setText("Company Leave Policy Overview.");

            XWPFTable table = doc.createTable(1, 2);
            XWPFTableRow row = table.getRow(0);
            row.getCell(0).setText("Annual Leave");
            row.getCell(1).setText("20 days");

            XWPFParagraph p2 = doc.createParagraph();
            p2.setPageBreak(true);
            p2.createRun().setText("Approval Workflow on Page Two.");

            doc.write(out);
            docxBytes = out.toByteArray();
        }

        List<ExtractedPage> pages = extractor.extract(docxBytes);

        assertThat(pages).hasSize(2);
        assertThat(pages.get(0).pageNumber()).isEqualTo(1);
        assertThat(pages.get(0).text()).contains("Company Leave Policy Overview.");
        assertThat(pages.get(0).text()).contains("Annual Leave | 20 days");
        assertThat(pages.get(1).pageNumber()).isEqualTo(2);
        assertThat(pages.get(1).text()).contains("Approval Workflow on Page Two.");
    }

    @Test
    void extract_throwsEmptyDocumentException_whenDocxHasNoText() throws IOException {
        byte[] emptyDocx;
        try (XWPFDocument doc = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.createParagraph();
            doc.write(out);
            emptyDocx = out.toByteArray();
        }

        assertThatThrownBy(() -> extractor.extract(emptyDocx))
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
    void extract_throwsDocumentExtractionException_whenDocxBytesAreCorrupt() {
        byte[] invalidBytes = "not-a-docx-archive".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> extractor.extract(invalidBytes))
                .isInstanceOf(DocumentExtractionException.class)
                .hasMessageContaining("Failed to extract text from DOCX");
    }
}
