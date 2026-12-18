package com.labellens.label_lens_backend.extraction;

import com.labellens.label_lens_backend.auth.AppUserRepository;
import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.config.OcrProperties;
import com.labellens.label_lens_backend.extraction.ExtractionDtos.ExtractionResponse;
import com.labellens.label_lens_backend.extraction.ocr.OcrEngine;
import com.labellens.label_lens_backend.extraction.ocr.OcrException;
import com.labellens.label_lens_backend.extraction.ocr.OcrResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Extraction stage (separate from analysis):
 * <ol>
 *     <li>validate the upload</li>
 *     <li>OCR with standard, then enhanced preprocessing</li>
 *     <li>assess OCR quality; only if it fails, send the image to a vision-capable model</li>
 *     <li>if both fail, ask for a clearer photo (nothing is invented)</li>
 * </ol>
 * The OCR outcome is stored and reported even when the vision fallback produced the text.
 */
@Service
public class ExtractionService {

    private static final Logger log = LoggerFactory.getLogger(ExtractionService.class);
    private static final Set<String> ROLES = Set.of("label", "packaging");
    private static final String CLEARER_PHOTO = "Please upload a sharper, well-lit photo where the label text fills the "
            + "frame, or type the ingredients instead.";

    private final ImageValidator validator;
    private final OcrEngine ocrEngine;
    private final OcrQualityEvaluator evaluator;
    private final LabelTextParser parser;
    private final VisionExtractionService vision;
    private final LabelExtractionRepository extractions;
    private final AppUserRepository users;
    private final ExtractionRateLimiter rateLimiter;
    private final OcrProperties properties;
    private final Clock clock;

    public ExtractionService(ImageValidator validator, OcrEngine ocrEngine, OcrQualityEvaluator evaluator,
                             LabelTextParser parser, VisionExtractionService vision, LabelExtractionRepository extractions,
                             AppUserRepository users, ExtractionRateLimiter rateLimiter, OcrProperties properties,
                             Clock clock) {
        this.validator = validator;
        this.ocrEngine = ocrEngine;
        this.evaluator = evaluator;
        this.parser = parser;
        this.vision = vision;
        this.extractions = extractions;
        this.users = users;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.clock = clock;
    }

    private record OcrAttempt(OcrAssessment assessment, OcrResult result) {
    }

    public ExtractionResponse extract(Long userId, MultipartFile file, String role) {
        String normalizedRole = role == null || role.isBlank() ? "label" : role.strip().toLowerCase();
        if (!ROLES.contains(normalizedRole)) {
            throw ApiException.badRequest("INVALID_ROLE", "role must be 'label' or 'packaging'.");
        }
        ValidatedImage image = validator.validate(file);   // validation before rate limiting: bad files cost nothing
        rateLimiter.acquire(userId);
        byte[] storedJpeg = ImageProcessing.toJpeg(image.image(), 1600, 0.85f);

        OcrAttempt ocr = runOcr(image.image());
        LabelExtraction extraction = newExtraction(userId, normalizedRole, image, storedJpeg, ocr);
        List<String> notes = new ArrayList<>();

        if (ocr.assessment().good()) {
            LabelFields fields = parser.parse(ocr.result());
            extraction.setMethod("ocr");
            extraction.applyFields(fields);
            if ("label".equals(normalizedRole) && fields.ingredients() == null) {
                notes.add("No ingredient list was recognised. Check the text, or photograph the ingredient panel.");
            }
            if (ocr.assessment().confidence() < 80) {
                notes.add("Some words may be misread (OCR confidence " + Math.round(ocr.assessment().confidence())
                        + "%). Compare the text with the label.");
            }
            log.info("Extraction {}: OCR ok (confidence {})", normalizedRole, ocr.assessment().confidence());
        } else {
            log.info("Extraction {}: OCR {} -> vision fallback", normalizedRole, ocr.assessment().status());
            if (!vision.available()) {
                throw extractionFailed(ocr.assessment(), "AI image reading is not configured on this server.", null);
            }
            VisionExtractionService.VisionResult result = vision.extract(storedJpeg);
            extraction.setVisionProvider(result.provider());
            extraction.setVisionModel(result.model());
            if (!result.success() && result.temporaryFailure()) {
                // The photo may be fine: the AI reader is busy, so say so instead of asking for a new photo.
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "VISION_UNAVAILABLE",
                        "OCR could not read this photo reliably (" + String.join(" ", ocr.assessment().reasons())
                                + ") and the AI image reader used in that case is busy right now. "
                                + result.failureReason() + " You can also type the ingredients instead.",
                        result.retryAfterSeconds(), null);
            }
            if (!result.success()) {
                throw extractionFailed(ocr.assessment(), result.failureReason(), result.retryAfterSeconds());
            }
            extraction.setVisionStatus("SUCCESS");
            extraction.setMethod("vision");
            extraction.applyFields(result.fields());
            notes.add("OCR could not read this photo reliably (" + String.join(" ", ocr.assessment().reasons())
                    + ") The text below was read by an AI image reader instead. Check it carefully against the label.");
            if (!"good".equals(result.legibility())) {
                notes.add("The AI image reader rated legibility as '" + result.legibility() + "'.");
            }
            notes.addAll(result.issues());
        }
        extraction.setQualityNotes(String.join("\n", notes));
        extractions.save(extraction);
        return toResponse(extraction, ocr.assessment().reasons());
    }

    /** User-requested AI re-read of an image whose OCR text looked wrong. At most once per extraction. */
    public ExtractionResponse retryWithVision(Long userId, String publicId) {
        LabelExtraction extraction = requireOwned(userId, publicId);
        if ("vision".equals(extraction.getMethod())) {
            return toResponse(extraction, List.of());
        }
        if (!vision.available()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "VISION_NOT_AVAILABLE",
                    "AI image reading is not configured on this server.");
        }
        rateLimiter.acquire(userId);
        VisionExtractionService.VisionResult result = vision.extract(extraction.getImageJpeg());
        if (!result.success() && result.temporaryFailure()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "VISION_UNAVAILABLE",
                    "The AI image reader is busy right now. " + result.failureReason()
                            + " Your OCR text is unchanged.", result.retryAfterSeconds(), null);
        }
        if (!result.success()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "VISION_FAILED",
                    "The AI image reader could not read this photo either (" + result.failureReason() + "). "
                            + "Your OCR text is unchanged. " + CLEARER_PHOTO, result.retryAfterSeconds(), null);
        }
        extraction.setMethod("vision");
        extraction.setVisionProvider(result.provider());
        extraction.setVisionModel(result.model());
        extraction.setVisionStatus("SUCCESS");
        extraction.applyFields(result.fields());
        List<String> notes = new ArrayList<>();
        notes.add("Read by an AI image reader at your request. Check it carefully against the label.");
        notes.addAll(result.issues());
        extraction.setQualityNotes(String.join("\n", notes));
        extractions.save(extraction);
        return toResponse(extraction, List.of());
    }

    public LabelExtraction requireOwned(Long userId, String publicId) {
        if (publicId == null || !publicId.matches("^[0-9a-fA-F-]{36}$")) {
            throw ApiException.notFound("Extraction not found.");
        }
        LabelExtraction extraction = extractions.findOwned(publicId, userId)
                .orElseThrow(() -> ApiException.notFound("Extraction not found."));
        if (extraction.getExpiresAt().isBefore(clock.instant())) {
            throw new ApiException(HttpStatus.GONE, "EXTRACTION_EXPIRED",
                    "This upload has expired. Please upload the photo again.");
        }
        return extraction;
    }

    public void markUsed(List<LabelExtraction> used, Long scanId) {
        for (LabelExtraction extraction : used) {
            extraction.setUsedInScanId(scanId);
            extractions.save(extraction);
        }
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 120_000)
    public void purgeExpired() {
        int removed = extractions.deleteExpired(clock.instant());
        if (removed > 0) {
            log.info("Purged {} expired label extractions", removed);
        }
    }

    private OcrAttempt runOcr(BufferedImage image) {
        if (!ocrEngine.isAvailable()) {
            return new OcrAttempt(new OcrAssessment("UNAVAILABLE", 0, 0, List.of(ocrEngine.unavailableReason())),
                    OcrResult.empty());
        }
        try {
            OcrResult standard = ocrEngine.recognize(ImageProcessing.prepareForOcr(image, false));
            OcrAssessment standardAssessment = evaluator.assess(standard);
            if (standardAssessment.good()) {
                return new OcrAttempt(standardAssessment, standard);
            }
            OcrResult enhanced = ocrEngine.recognize(ImageProcessing.prepareForOcr(image, true));
            OcrAssessment enhancedAssessment = evaluator.assess(enhanced);
            if (enhancedAssessment.good() || enhanced.confidence() > standard.confidence()) {
                return new OcrAttempt(enhancedAssessment, enhanced);
            }
            return new OcrAttempt(standardAssessment, standard);
        } catch (OcrException e) {
            log.warn("OCR failed: {}", e.getMessage());
            return new OcrAttempt(new OcrAssessment("FAILED", 0, 0, List.of(e.getMessage())), OcrResult.empty());
        }
    }

    private LabelExtraction newExtraction(Long userId, String role, ValidatedImage image, byte[] jpeg, OcrAttempt ocr) {
        LabelExtraction extraction = new LabelExtraction();
        extraction.setPublicId(UUID.randomUUID().toString());
        extraction.setUser(users.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Your session is no longer valid.")));
        extraction.setRole(role);
        extraction.setOcrEngine(ocrEngine.name());
        extraction.setOcrStatus(ocr.assessment().status());
        extraction.setOcrConfidence(ocr.assessment().confidence());
        extraction.setOcrText(ocr.result().text() == null || ocr.result().text().isBlank() ? null : ocr.result().text());
        extraction.setImageJpeg(jpeg);
        extraction.setImageSha256(image.sha256());
        extraction.setImageWidth(image.width());
        extraction.setImageHeight(image.height());
        Instant now = clock.instant();
        extraction.setCreatedAt(now);
        extraction.setExpiresAt(now.plus(Duration.ofHours(properties.extractionTtlHours())));
        return extraction;
    }

    private static ApiException extractionFailed(OcrAssessment ocr, String visionReason, Long retryAfter) {
        String message = "We couldn't read the text on this photo. OCR: " + String.join(" ", ocr.reasons())
                + " AI image reader: " + visionReason + " " + CLEARER_PHOTO;
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "EXTRACTION_FAILED", message, retryAfter, null);
    }

    private ExtractionResponse toResponse(LabelExtraction e, List<String> ocrReasons) {
        List<String> notes = e.getQualityNotes() == null || e.getQualityNotes().isBlank()
                ? List.of() : List.of(e.getQualityNotes().split("\n"));
        ExtractionDtos.VisionInfo visionInfo = e.getVisionStatus() == null ? null
                : new ExtractionDtos.VisionInfo(e.getVisionStatus(), e.getVisionProvider(), e.getVisionModel(), null, List.of());
        return new ExtractionResponse(e.getPublicId(), e.getRole(), e.getMethod(),
                new ExtractionDtos.OcrInfo(e.getOcrEngine(), e.getOcrStatus(), e.getOcrConfidence(), ocrReasons),
                visionInfo, ExtractionDtos.Fields.from(e.fields()), e.getIngredientsText() != null, notes,
                "ocr".equals(e.getMethod()) && vision.available(),
                e.getImageWidth() == null ? 0 : e.getImageWidth(), e.getImageHeight() == null ? 0 : e.getImageHeight(),
                e.getExpiresAt());
    }
}
