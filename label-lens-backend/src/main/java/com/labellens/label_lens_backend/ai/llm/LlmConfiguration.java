package com.labellens.label_lens_backend.ai.llm;

import com.labellens.label_lens_backend.config.LlmProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

@Configuration
public class LlmConfiguration {

    private static final Logger log = LoggerFactory.getLogger(LlmConfiguration.class);

    /** Provider order = fallback order: Groq first, then the configured secondary provider. */
    @Bean
    public LlmRouter llmRouter(LlmProperties properties, ObjectMapper objectMapper, Clock clock) {
        List<LlmProvider> providers = List.of(
                new OpenAiCompatibleProvider(properties.primary(), objectMapper),
                new OpenAiCompatibleProvider(properties.fallback(), objectMapper));
        for (LlmProvider provider : providers) {
            // Log configuration state only: never keys.
            log.info("LLM provider '{}': text={} (model={}), vision={} (model={})", provider.name(),
                    provider.isConfigured(), blankToDash(provider.textModel()), provider.supportsVision(),
                    blankToDash(provider.visionModel()));
        }
        return new LlmRouter(providers, clock, Duration.ofSeconds(properties.failureCooldownSeconds()),
                properties.maxRetryWaitSeconds());
    }

    private static String blankToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }
}
