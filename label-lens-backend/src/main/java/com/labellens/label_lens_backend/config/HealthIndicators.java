package com.labellens.label_lens_backend.config;

import com.labellens.label_lens_backend.ai.llm.LlmRouter;
import com.labellens.label_lens_backend.extraction.ocr.OcrEngine;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Actuator health contributors. Details are hidden from anonymous callers
 * (management.endpoint.health.show-details=never); no secrets are ever included.
 * OCR and LLM problems degrade features but do not take the service down, so they report
 * UP with details; the database indicator (auto-configured) decides overall health.
 */
@Configuration
public class HealthIndicators {

    @Bean
    public HealthIndicator ocrHealthIndicator(OcrEngine ocrEngine) {
        return () -> Health.up()
                .withDetail("engine", ocrEngine.name())
                .withDetail("available", ocrEngine.isAvailable())
                .build();
    }

    @Bean
    public HealthIndicator llmHealthIndicator(LlmRouter router) {
        return () -> {
            Health.Builder builder = router.textAvailable() ? Health.up() : Health.unknown();
            router.status().forEach(provider -> builder.withDetail(provider.name(),
                    java.util.Map.of("configured", provider.configured(), "vision", provider.visionAvailable(),
                            "coolingDown", provider.coolingDownUntil() != null)));
            return builder.build();
        };
    }
}
