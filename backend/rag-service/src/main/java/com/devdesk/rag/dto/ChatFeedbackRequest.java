package com.devdesk.rag.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload for rating an assistant answer (1 = helpful, -1 = not helpful).
 */
public record ChatFeedbackRequest(
        @NotNull(message = "Feedback rating is required")
        Integer feedback
) {
    @AssertTrue(message = "Feedback must be 1 (helpful) or -1 (not helpful)")
    public boolean isValidFeedbackValue() {
        return feedback == null || feedback == 1 || feedback == -1;
    }
}
