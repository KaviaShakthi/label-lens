package com.labellens.label_lens_backend.extraction;

import java.time.Instant;
import java.util.List;

public final class ExtractionDtos {

    private ExtractionDtos() {
    }

    /**
     * method: "ocr" when OCR succeeded, "vision" when OCR failed (or the user asked) and an AI image reader
     * transcribed the label. The OCR outcome is always reported, never hidden.
     */
    public record ExtractionResponse(
            String id,
            String role,
            String method,
            OcrInfo ocr,
            VisionInfo vision,
            Fields fields,
            boolean ingredientListFound,
            List<String> qualityNotes,
            boolean visionRetryAvailable,
            int imageWidth,
            int imageHeight,
            Instant expiresAt
    ) {
    }

    public record OcrInfo(String engine, String status, Double confidence, List<String> reasons) {
    }

    public record VisionInfo(String status, String provider, String model, String legibility, List<String> issues) {
    }

    public record Fields(String productName, String ingredients, String nutrition, String allergens, String warnings,
                         String manufacturer, String other) {

        static Fields from(LabelFields f) {
            return new Fields(f.productName(), f.ingredients(), f.nutrition(), f.allergens(), f.warnings(),
                    f.manufacturer(), f.other());
        }
    }
}
