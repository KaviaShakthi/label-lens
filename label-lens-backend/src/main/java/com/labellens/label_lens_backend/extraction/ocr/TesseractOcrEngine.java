package com.labellens.label_lens_backend.extraction.ocr;

import com.labellens.label_lens_backend.config.OcrProperties;
import jakarta.annotation.PreDestroy;
import com.sun.jna.Pointer;
import net.sourceforge.tess4j.ITessAPI;
import net.sourceforge.tess4j.TessAPI;
import net.sourceforge.tess4j.Tesseract;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tesseract 5 (LSTM) via Tess4J. Windows natives are bundled with Tess4J; on Linux the
 * system libtesseract (apt: tesseract-ocr) is used. Recognition runs on a bounded pool so
 * concurrent uploads cannot exhaust CPU/memory, and each call has a timeout.
 */
public class TesseractOcrEngine implements OcrEngine {

    private static final Logger log = LoggerFactory.getLogger(TesseractOcrEngine.class);

    private final OcrProperties properties;
    private final ExecutorService executor;
    private volatile Boolean available;
    private volatile String unavailableReason;

    public TesseractOcrEngine(OcrProperties properties) {
        this.properties = properties;
        AtomicInteger counter = new AtomicInteger();
        this.executor = Executors.newFixedThreadPool(properties.maxConcurrent(), runnable -> {
            Thread thread = new Thread(runnable, "ocr-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public String name() {
        return "tesseract";
    }

    @Override
    public boolean isAvailable() {
        if (available == null) {
            synchronized (this) {
                if (available == null) {
                    available = selfTest();
                }
            }
        }
        return available;
    }

    @Override
    public String unavailableReason() {
        return isAvailable() ? null : unavailableReason;
    }

    @Override
    public OcrResult recognize(BufferedImage preparedImage) {
        if (!isAvailable()) {
            throw new OcrException(unavailableReason);
        }
        Future<OcrResult> future = executor.submit(() -> doRecognize(preparedImage));
        try {
            return future.get(properties.timeoutSeconds(), TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new OcrException("OCR timed out after " + properties.timeoutSeconds() + " seconds.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OcrException("OCR was interrupted.", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof OcrException ocrException) {
                throw ocrException;
            }
            // Technical detail goes to the log only; users see a plain explanation.
            log.warn("Tesseract error: {}: {}", cause.getClass().getName(), cause.getMessage());
            throw new OcrException("The OCR engine could not process this photo.", cause);
        }
    }

    private LineReader newTesseract() {
        LineReader tesseract = new LineReader();
        tesseract.setDatapath(Path.of(properties.tessdataPath()).toAbsolutePath().toString());
        tesseract.setLanguage(properties.language());
        tesseract.setOcrEngineMode(ITessAPI.TessOcrEngineMode.OEM_LSTM_ONLY);
        tesseract.setPageSegMode(ITessAPI.TessPageSegMode.PSM_AUTO);
        tesseract.setVariable("user_defined_dpi", "300");
        // Silence Tesseract's informational stderr output ("Estimating resolution ...").
        boolean windows = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows");
        tesseract.setVariable("debug_file", windows ? "NUL" : "/dev/null");
        return tesseract;
    }

    private OcrResult doRecognize(BufferedImage image) throws IOException {
        List<OcrResult.Line> lines = newTesseract().readTextLines(image);
        if (lines.isEmpty()) {
            return OcrResult.empty();
        }
        List<Integer> heights = lines.stream().map(OcrResult.Line::height).sorted().toList();
        int medianHeight = Math.max(1, heights.get(heights.size() / 2));
        StringBuilder text = new StringBuilder();
        double weighted = 0;
        long characters = 0;
        OcrResult.Line previous = null;
        for (OcrResult.Line line : lines) {
            if (previous != null) {
                int gap = line.top() - (previous.top() + previous.height());
                text.append(gap > medianHeight * 0.9 ? "\n\n" : "\n");
            }
            text.append(line.text());
            weighted += line.confidence() * line.text().length();
            characters += line.text().length();
            previous = line;
        }
        return new OcrResult(text.toString(), characters == 0 ? 0 : weighted / characters, List.copyOf(lines));
    }

    /** Verifies language data and native library by recognising a tiny generated image. */
    private boolean selfTest() {
        Path traineddata = Path.of(properties.tessdataPath(), properties.language() + ".traineddata");
        if (!Files.isRegularFile(traineddata)) {
            unavailableReason = "Tesseract language data not found at " + traineddata.toAbsolutePath()
                    + ". Set TESSDATA_PATH (see README).";
            log.warn("OCR unavailable: {}", unavailableReason);
            return false;
        }
        try {
            BufferedImage sample = new BufferedImage(360, 80, BufferedImage.TYPE_BYTE_GRAY);
            Graphics2D g = sample.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 360, 80);
            g.setColor(Color.BLACK);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 36));
            g.drawString("Label Lens", 20, 55);
            g.dispose();
            String text = newTesseract().doOCR(sample);
            log.info("OCR engine ready: Tesseract (lang={}, tessdata={}) self-test read '{}'", properties.language(),
                    traineddata.getParent().toAbsolutePath(), text == null ? "" : text.strip());
            return true;
        } catch (Throwable e) {
            unavailableReason = "Tesseract could not be loaded (" + e.getClass().getSimpleName()
                    + "). Install Tesseract 5 / libtesseract on this server.";
            log.warn("OCR unavailable: {}", unavailableReason, e);
            return false;
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    /**
     * Text-line iteration over a Tesseract result. Tess4J's {@code getWords()} dereferences the
     * result iterator without a null check, which crashes natively ("Invalid memory access") when
     * Tesseract finds no text block at all, e.g. on a sideways photo. This performs the same steps
     * with the missing checks, and decodes the text explicitly as UTF-8.
     */
    static final class LineReader extends Tesseract {

        List<OcrResult.Line> readTextLines(BufferedImage image) throws IOException {
            init();
            setVariables();
            try {
                setImage(image);
                TessAPI api = getAPI();
                ITessAPI.TessBaseAPI handle = getHandle();
                // A non-zero result means page segmentation found nothing ("Empty page"); there is no result
                // to iterate, which is exactly the case where Tess4J's getWords() dereferences null.
                if (api.TessBaseAPIRecognize(handle, null) != 0) {
                    return List.of();
                }
                ITessAPI.TessResultIterator iterator = api.TessBaseAPIGetIterator(handle);
                if (iterator == null) {
                    return List.of();
                }
                List<OcrResult.Line> lines = new ArrayList<>();
                int level = ITessAPI.TessPageIteratorLevel.RIL_TEXTLINE;
                try {
                    ITessAPI.TessPageIterator page = api.TessResultIteratorGetPageIterator(iterator);
                    api.TessPageIteratorBegin(page);
                    do {
                        Pointer textPointer = api.TessResultIteratorGetUTF8Text(iterator, level);
                        if (textPointer == null) {
                            continue;
                        }
                        String text = textPointer.getString(0, "UTF-8").strip();
                        api.TessDeleteText(textPointer);
                        if (text.isEmpty()) {
                            continue;
                        }
                        float confidence = api.TessResultIteratorConfidence(iterator, level);
                        IntBuffer left = IntBuffer.allocate(1);
                        IntBuffer top = IntBuffer.allocate(1);
                        IntBuffer right = IntBuffer.allocate(1);
                        IntBuffer bottom = IntBuffer.allocate(1);
                        api.TessPageIteratorBoundingBox(page, level, left, top, right, bottom);
                        int y = top.get(0);
                        lines.add(new OcrResult.Line(text, confidence, y, Math.max(1, bottom.get(0) - y)));
                    } while (api.TessPageIteratorNext(page, level) != 0);
                } finally {
                    api.TessResultIteratorDelete(iterator);
                }
                return lines;
            } finally {
                dispose();
            }
        }
    }
}
