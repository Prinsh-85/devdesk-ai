package com.devdesk.rag.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Grounded source citation linking an assistant answer back to a document chunk.
 */
@Embeddable
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatCitation {

    private UUID documentId;

    @Column(length = 255)
    private String originalFileName;

    private Integer pageNumber;

    private Integer chunkIndex;

    private Double score;

    @Column(columnDefinition = "TEXT")
    private String excerpt;
}
