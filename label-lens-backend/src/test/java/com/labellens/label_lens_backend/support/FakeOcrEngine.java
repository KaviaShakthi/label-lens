package com.labellens.label_lens_backend.support;

import com.labellens.label_lens_backend.extraction.ocr.OcrEngine;
import com.labellens.label_lens_backend.extraction.ocr.OcrException;
import com.labellens.label_lens_backend.extraction.ocr.OcrResult;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Deterministic OCR engine for tests: returns whatever result the test configures. */
public class FakeOcrEngine implements OcrEngine {

    private volatile OcrResult next = OcrResult.empty();
    private volatile boolean fail;
    private final AtomicInteger calls = new AtomicInteger();

    public void willReturn(String text, double confidence) {
        this.next = new OcrResult(text, confidence, List.of(new OcrResult.Line(text.split("\n")[0], confidence, 10, 40)));
        this.fail = false;
    }

    public void willFail() {
        this.fail = true;
    }

    public int calls() {
        return calls.get();
    }

    public void reset() {
        next = OcrResult.empty();
        fail = false;
        calls.set(0);
    }

    @Override
    public String name() {
        return "fake";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String unavailableReason() {
        return null;
    }

    @Override
    public OcrResult recognize(BufferedImage preparedImage) {
        calls.incrementAndGet();
        if (fail) {
            throw new OcrException("simulated OCR crash");
        }
        return next;
    }
}
