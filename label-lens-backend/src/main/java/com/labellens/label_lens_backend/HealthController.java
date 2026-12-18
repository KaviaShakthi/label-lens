package com.labellens.label_lens_backend;

import com.labellens.label_lens_backend.ai.llm.LlmRouter;
import com.labellens.label_lens_backend.config.ProductLookupProperties;
import com.labellens.label_lens_backend.extraction.ocr.OcrEngine;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class HealthController {

    private final LlmRouter llmRouter;
    private final OcrEngine ocrEngine;
    private final ProductLookupProperties productProperties;

    public HealthController(LlmRouter llmRouter, OcrEngine ocrEngine, ProductLookupProperties productProperties) {
        this.llmRouter = llmRouter;
        this.ocrEngine = ocrEngine;
        this.productProperties = productProperties;
    }

    /** Kept from the original project for compatibility. */
    @GetMapping("/api/test")
    public String test() {
        return "Label Lens backend is working!";
    }

    /**
     * Public capability summary for the UI. Reports which features are configured, never keys or URLs.
     * Infrastructure health (database etc.) is at /actuator/health.
     */
    @GetMapping("/api/health")
    public Health health() {
        List<LlmRouter.ProviderStatus> providers = llmRouter.status();
        boolean primary = !providers.isEmpty() && providers.get(0).configured();
        boolean fallback = providers.size() > 1 && providers.get(1).configured();
        return new Health("ok",
                new Ai(llmRouter.textAvailable(), primary, fallback, llmRouter.visionAvailable()),
                new Ocr(ocrEngine.name(), ocrEngine.isAvailable()),
                productProperties.enabled());
    }

    public record Health(String status, Ai ai, Ocr ocr, boolean productLookupEnabled) {
    }

    public record Ai(boolean available, boolean primaryConfigured, boolean fallbackConfigured, boolean visionAvailable) {
    }

    public record Ocr(String engine, boolean available) {
    }
}
