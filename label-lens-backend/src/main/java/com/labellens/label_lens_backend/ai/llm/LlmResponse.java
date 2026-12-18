package com.labellens.label_lens_backend.ai.llm;

/**
 * @param provider     configured provider name (e.g. "groq")
 * @param fallbackUsed true when the primary provider was skipped or failed and another provider answered
 */
public record LlmResponse(
        String content,
        String finishReason,
        int promptTokens,
        int completionTokens,
        String provider,
        String model,
        boolean fallbackUsed
) {

    public boolean truncated() {
        return "length".equals(finishReason);
    }

    public LlmResponse withFallback(boolean fallback) {
        return new LlmResponse(content, finishReason, promptTokens, completionTokens, provider, model, fallback);
    }
}
