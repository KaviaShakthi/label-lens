package com.labellens.label_lens_backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the primary (Groq) and secondary LLM providers. API keys are
 * bound from environment variables only and are never logged or returned.
 */
@ConfigurationProperties(prefix = "labellens.llm")
public record LlmProperties(
        Provider primary,
        Provider fallback,
        int maxRetryWaitSeconds,
        int failureCooldownSeconds
) {

    public LlmProperties {
        primary = primary == null ? Provider.empty("groq") : primary;
        fallback = fallback == null ? Provider.empty("fallback") : fallback;
        maxRetryWaitSeconds = maxRetryWaitSeconds <= 0 ? 10 : maxRetryWaitSeconds;
        failureCooldownSeconds = failureCooldownSeconds < 0 ? 30 : failureCooldownSeconds;
    }

    public record Provider(
            String name,
            String apiKey,
            String baseUrl,
            String model,
            String visionModel,
            int timeoutSeconds,
            int maxRetries,
            int maxCompletionTokens,
            boolean jsonMode
    ) {

        public Provider {
            name = name == null || name.isBlank() ? "provider" : name.strip();
            timeoutSeconds = timeoutSeconds <= 0 ? 60 : timeoutSeconds;
            maxRetries = Math.max(0, Math.min(maxRetries, 2));
            maxCompletionTokens = maxCompletionTokens <= 0 ? 4096 : maxCompletionTokens;
        }

        static Provider empty(String name) {
            return new Provider(name, null, null, null, null, 60, 1, 4096, true);
        }

        public boolean isConfigured() {
            return notBlank(apiKey) && notBlank(baseUrl) && notBlank(model)
                    && !apiKey.strip().equalsIgnoreCase("YOUR_GROQ_API_KEY_HERE");
        }

        public boolean visionConfigured() {
            return notBlank(apiKey) && notBlank(baseUrl) && notBlank(visionModel);
        }

        private static boolean notBlank(String value) {
            return value != null && !value.isBlank();
        }
    }
}
