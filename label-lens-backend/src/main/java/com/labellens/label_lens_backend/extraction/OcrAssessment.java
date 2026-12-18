package com.labellens.label_lens_backend.extraction;

import java.util.List;

/**
 * Quality verdict for one OCR result.
 * status: GOOD | LOW_CONFIDENCE | INSUFFICIENT_TEXT | GARBLED | NO_TEXT | FAILED | UNAVAILABLE
 */
public record OcrAssessment(String status, double confidence, int letterCount, List<String> reasons) {

    public boolean good() {
        return "GOOD".equals(status);
    }
}
