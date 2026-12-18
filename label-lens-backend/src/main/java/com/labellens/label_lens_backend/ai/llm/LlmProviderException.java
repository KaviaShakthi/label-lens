package com.labellens.label_lens_backend.ai.llm;

/**
 * A failure of one provider. The router decides whether another provider is tried.
 * Messages never contain API keys or request content.
 */
public class LlmProviderException extends RuntimeException {

    public enum Kind {
        NOT_CONFIGURED,
        RATE_LIMITED,
        TIMEOUT,
        UNAVAILABLE,
        AUTH_FAILED,
        MODEL_NOT_FOUND,
        VISION_UNSUPPORTED,
        PAYLOAD_TOO_LARGE,
        BAD_REQUEST,
        EMPTY_RESPONSE,
        INVALID_JSON_OUTPUT
    }

    private final Kind kind;
    private final String provider;
    private final Long retryAfterSeconds;

    public LlmProviderException(Kind kind, String provider, String message, Long retryAfterSeconds, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.provider = provider;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public LlmProviderException(Kind kind, String provider, String message) {
        this(kind, provider, message, null, null);
    }

    public Kind kind() {
        return kind;
    }

    public String provider() {
        return provider;
    }

    public Long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
