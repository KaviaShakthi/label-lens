package com.labellens.label_lens_backend.extraction.ocr;

import com.labellens.label_lens_backend.config.OcrProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OcrEngineConfiguration {

    private static final Logger log = LoggerFactory.getLogger(OcrEngineConfiguration.class);

    /** OCR_ENGINE selects the implementation: "tesseract" (default) or "none". */
    @Bean
    @ConditionalOnMissingBean(OcrEngine.class)
    public OcrEngine ocrEngine(OcrProperties properties) {
        return switch (properties.engine()) {
            case "tesseract" -> new TesseractOcrEngine(properties);
            case "none", "disabled" -> new DisabledOcrEngine();
            default -> {
                log.warn("Unknown OCR_ENGINE '{}'; OCR disabled (vision fallback only).", properties.engine());
                yield new DisabledOcrEngine();
            }
        };
    }
}
