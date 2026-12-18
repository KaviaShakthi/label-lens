package com.labellens.label_lens_backend.ai.llm;

import java.util.List;

/**
 * Provider-neutral chat request. {@code purpose} is used for logging only.
 */
public record LlmRequest(
        String purpose,
        String systemPrompt,
        String userText,
        List<LlmImage> images,
        int maxTokens,
        double temperature
) {

    public LlmRequest {
        images = images == null ? List.of() : List.copyOf(images);
    }

    public boolean requiresVision() {
        return !images.isEmpty();
    }

    public static LlmRequest text(String purpose, String systemPrompt, String userText, int maxTokens, double temperature) {
        return new LlmRequest(purpose, systemPrompt, userText, List.of(), maxTokens, temperature);
    }
}
