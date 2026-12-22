package com.devdesk.rag.service;

import com.devdesk.rag.config.ChunkingProperties;
import com.devdesk.rag.dto.ExtractedPage;
import com.devdesk.rag.exception.InvalidChunkingConfigurationException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TextChunkerTest {

    @Test
    void chunk_splitsLongPageWithConfiguredOverlapAndPreservesPageNumbers() {
        ChunkingProperties props = new ChunkingProperties();
        props.setChunkSize(35);
        props.setChunkOverlap(10);
        TextChunker chunker = new TextChunker(props);

        List<ExtractedPage> pages = List.of(
                new ExtractedPage(1, "alpha bravo charlie delta echo foxtrot golf hotel"),
                new ExtractedPage(2, "india juliet kilo")
        );

        List<TextChunker.TextChunk> chunks = chunker.chunk(pages);

        assertThat(chunks.size()).isGreaterThanOrEqualTo(3);
        assertThat(chunks).extracting(TextChunker.TextChunk::chunkIndex)
                .containsExactlyElementsOf(java.util.stream.IntStream.range(0, chunks.size()).boxed().toList());

        List<TextChunker.TextChunk> page1Chunks = chunks.stream()
                .filter(c -> c.pageNumber() == 1)
                .toList();
        assertThat(page1Chunks.size()).isGreaterThanOrEqualTo(2);
        assertThat(page1Chunks).allSatisfy(c -> assertThat(c.content().length()).isLessThanOrEqualTo(35));

        // Verify overlap: words from the tail of chunk 0 reappear in chunk 1
        String firstChunk = page1Chunks.get(0).content();
        String secondChunk = page1Chunks.get(1).content();
        String lastWordOfFirst = firstChunk.substring(firstChunk.lastIndexOf(' ') + 1);
        assertThat(secondChunk).contains(lastWordOfFirst);

        TextChunker.TextChunk lastChunk = chunks.getLast();
        assertThat(lastChunk.pageNumber()).isEqualTo(2);
        assertThat(lastChunk.content()).isEqualTo("india juliet kilo");
    }

    @Test
    void chunk_returnsSingleChunk_whenPageFitsWithinChunkSize() {
        ChunkingProperties props = new ChunkingProperties();
        props.setChunkSize(200);
        props.setChunkOverlap(50);
        TextChunker chunker = new TextChunker(props);

        List<TextChunker.TextChunk> chunks = chunker.chunk(List.of(new ExtractedPage(3, "Short   page   text.")));

        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).pageNumber()).isEqualTo(3);
        assertThat(chunks.get(0).chunkIndex()).isZero();
        assertThat(chunks.get(0).content()).isEqualTo("Short page text.");
    }

    @Test
    void chunk_throwsInvalidChunkingConfigurationException_whenOverlapEqualsOrExceedsChunkSize() {
        ChunkingProperties props = new ChunkingProperties();
        props.setChunkSize(50);
        props.setChunkOverlap(50);
        TextChunker chunker = new TextChunker(props);

        assertThatThrownBy(() -> chunker.chunk(List.of(new ExtractedPage(1, "hello world"))))
                .isInstanceOf(InvalidChunkingConfigurationException.class)
                .hasMessageContaining("chunkOverlap");
    }

    @Test
    void chunk_throwsInvalidChunkingConfigurationException_whenChunkSizeIsNonPositive() {
        ChunkingProperties props = new ChunkingProperties();
        props.setChunkSize(0);
        props.setChunkOverlap(0);
        TextChunker chunker = new TextChunker(props);

        assertThatThrownBy(() -> chunker.chunk(List.of(new ExtractedPage(1, "hello world"))))
                .isInstanceOf(InvalidChunkingConfigurationException.class)
                .hasMessageContaining("chunkSize");
    }
}
