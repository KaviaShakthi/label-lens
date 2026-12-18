package com.labellens.label_lens_backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "labellens.ocr")
public record OcrProperties(
        String engine,
        String tessdataPath,
        String language,
        double minConfidence,
        int minLetters,
        int timeoutSeconds,
        int maxConcurrent,
        int extractionTtlHours
) {

    public OcrProperties {
        engine = engine == null || engine.isBlank() ? "tesseract" : engine.strip().toLowerCase();
        tessdataPath = tessdataPath == null || tessdataPath.isBlank() ? "./tessdata" : tessdataPath.strip();
        language = language == null || language.isBlank() ? "eng" : language.strip();
        minConfidence = minConfidence <= 0 ? 60 : minConfidence;
        minLetters = minLetters <= 0 ? 25 : minLetters;
        timeoutSeconds = timeoutSeconds <= 0 ? 45 : timeoutSeconds;
        maxConcurrent = maxConcurrent <= 0 ? 2 : maxConcurrent;
        extractionTtlHours = extractionTtlHours <= 0 ? 24 : extractionTtlHours;
    }
}
