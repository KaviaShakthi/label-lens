package com.labellens.label_lens_backend.extraction;

import com.labellens.label_lens_backend.config.OcrProperties;
import com.labellens.label_lens_backend.extraction.ocr.OcrResult;
import com.labellens.label_lens_backend.scan.TextQuality;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Decides whether OCR output is good enough to use, or whether the vision fallback is needed. */
@Component
public class OcrQualityEvaluator {

    private final OcrProperties properties;

    public OcrQualityEvaluator(OcrProperties properties) {
        this.properties = properties;
    }

    public OcrAssessment assess(OcrResult result) {
        String text = result.text() == null ? "" : result.text();
        int letters = (int) text.chars().filter(Character::isLetter).count();
        double confidence = Math.round(result.confidence() * 10) / 10.0;
        List<String> reasons = new ArrayList<>();
        if (letters < 5) {
            reasons.add("No readable text was found in the photo.");
            return new OcrAssessment("NO_TEXT", confidence, letters, reasons);
        }
        if (letters < properties.minLetters()) {
            reasons.add("Only a few characters could be read (" + letters + " letters).");
            return new OcrAssessment("INSUFFICIENT_TEXT", confidence, letters, reasons);
        }
        if (TextQuality.assess(text).likelyGarbled()) {
            reasons.add("The recognised text is garbled (many unusual characters or non-words).");
            return new OcrAssessment("GARBLED", confidence, letters, reasons);
        }
        if (confidence < properties.minConfidence()) {
            reasons.add("OCR confidence is low (" + Math.round(confidence) + "%, minimum "
                    + Math.round(properties.minConfidence()) + "%).");
            return new OcrAssessment("LOW_CONFIDENCE", confidence, letters, reasons);
        }
        return new OcrAssessment("GOOD", confidence, letters, reasons);
    }
}
