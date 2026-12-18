package com.labellens.label_lens_backend.ai.llm;

/**
 * A chat-completion provider. Implementations must be thread-safe, must never log
 * credentials or prompt content, and must throw {@link LlmProviderException} on failure.
 * To add a provider with a different API, implement this interface and register it in
 * {@link LlmConfiguration}.
 */
public interface LlmProvider {

    String name();

    boolean isConfigured();

    /** True only when a model that accepts image inputs has been configured for this provider. */
    boolean supportsVision();

    String textModel();

    String visionModel();

    LlmResponse complete(LlmRequest request);
}
