package com.labellens.label_lens_backend.extraction;

import com.labellens.label_lens_backend.config.OcrProperties;
import com.labellens.label_lens_backend.extraction.ocr.OcrResult;
import com.labellens.label_lens_backend.extraction.ocr.TesseractOcrEngine;
import com.labellens.label_lens_backend.support.TestImages;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Real OCR with Tesseract. Skipped when ./tessdata/eng.traineddata is not present. */
class TesseractOcrEngineTest {

    @Test
    void readsAGeneratedLabelAndPassesQualityChecks() {
        assumeTrue(Files.exists(Path.of("tessdata", "eng.traineddata")), "tessdata not installed");
        OcrProperties properties = new OcrProperties("tesseract", "./tessdata", "eng", 60, 25, 60, 1, 24);
        TesseractOcrEngine engine = new TesseractOcrEngine(properties);
        assertThat(engine.isAvailable()).as(engine.unavailableReason()).isTrue();

        OcrResult result = engine.recognize(ImageProcessing.prepareForOcr(TestImages.label(), false));
        assertThat(result.text()).containsIgnoringCase("glycerin").containsIgnoringCase("phenoxyethanol");
        assertThat(result.confidence()).isGreaterThan(70);
        OcrAssessment assessment = new OcrQualityEvaluator(properties).assess(result);
        assertThat(assessment.good()).as(assessment.reasons().toString()).isTrue();

        LabelFields fields = new LabelTextParser().parse(result);
        assertThat(fields.ingredients()).containsIgnoringCase("ingredients").containsIgnoringCase("citric acid");
        assertThat(fields.warnings()).containsIgnoringCase("external use");
        assertThat(fields.manufacturer()).containsIgnoringCase("glow labs");
        assertThat(fields.productName()).containsIgnoringCase("GLOW NATURALS");
    }

    @Test
    void noiseImageFailsQualityChecks() {
        assumeTrue(Files.exists(Path.of("tessdata", "eng.traineddata")), "tessdata not installed");
        OcrProperties properties = new OcrProperties("tesseract", "./tessdata", "eng", 60, 25, 60, 1, 24);
        TesseractOcrEngine engine = new TesseractOcrEngine(properties);
        OcrResult result = engine.recognize(ImageProcessing.prepareForOcr(TestImages.noise(900, 600), false));
        assertThat(new OcrQualityEvaluator(properties).assess(result).good()).isFalse();
    }

    @Test
    void photosWithoutRecognisableTextDoNotCrashTheEngine() {
        // Tess4J's getWords() crashed natively ("Invalid memory access") when no text block was found.
        assumeTrue(Files.exists(Path.of("tessdata", "eng.traineddata")), "tessdata not installed");
        OcrProperties properties = new OcrProperties("tesseract", "./tessdata", "eng", 60, 25, 60, 1, 24);
        TesseractOcrEngine engine = new TesseractOcrEngine(properties);
        OcrResult blank = engine.recognize(ImageProcessing.prepareForOcr(TestImages.solid(800, 600), false));
        assertThat(blank.text()).isBlank();
        OcrResult sideways = engine.recognize(ImageProcessing.prepareForOcr(TestImages.rotate90(TestImages.label()), true));
        assertThat(sideways).isNotNull();
    }
}
