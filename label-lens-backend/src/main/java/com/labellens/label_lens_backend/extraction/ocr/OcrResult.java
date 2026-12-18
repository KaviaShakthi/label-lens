package com.labellens.label_lens_backend.extraction.ocr;

import java.util.List;

/**
 * Raw OCR output.
 *
 * @param text       recognised text, lines separated by newlines and paragraphs by blank lines
 * @param confidence mean confidence 0-100 weighted by characters
 * @param lines      recognised lines with geometry (used e.g. to suggest the product name)
 */
public record OcrResult(String text, double confidence, List<Line> lines) {

    public record Line(String text, double confidence, int top, int height) {
    }

    public static OcrResult empty() {
        return new OcrResult("", 0, List.of());
    }
}
