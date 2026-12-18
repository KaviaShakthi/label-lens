package com.labellens.label_lens_backend.extraction.ocr;

import java.awt.image.BufferedImage;

/** OCR_ENGINE=none: OCR is skipped and every image goes to the vision fallback (if configured). */
public class DisabledOcrEngine implements OcrEngine {

    @Override
    public String name() {
        return "none";
    }

    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public String unavailableReason() {
        return "OCR is disabled (OCR_ENGINE=none).";
    }

    @Override
    public OcrResult recognize(BufferedImage preparedImage) {
        throw new OcrException(unavailableReason());
    }
}
