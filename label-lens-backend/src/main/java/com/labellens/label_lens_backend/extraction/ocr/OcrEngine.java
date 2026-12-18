package com.labellens.label_lens_backend.extraction.ocr;

import java.awt.image.BufferedImage;

/**
 * Replaceable OCR engine. Select an implementation with OCR_ENGINE; add a new engine by
 * implementing this interface and registering it in {@link OcrEngineConfiguration}.
 */
public interface OcrEngine {

    String name();

    /** Whether the engine can run in this environment (e.g. native library and language data present). */
    boolean isAvailable();

    /** Human-readable reason when {@link #isAvailable()} is false. */
    String unavailableReason();

    /** @throws OcrException when recognition fails or times out */
    OcrResult recognize(BufferedImage preparedImage);
}
