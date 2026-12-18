package com.labellens.label_lens_backend.scan;

import com.labellens.label_lens_backend.ai.AnalysisResponseParser;
import com.labellens.label_lens_backend.ai.AnalysisResult;
import com.labellens.label_lens_backend.ai.AnalysisService;
import com.labellens.label_lens_backend.auth.AppUserRepository;
import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.common.InputSanitizer;
import com.labellens.label_lens_backend.common.StringListConverter;
import com.labellens.label_lens_backend.common.TextUtils;
import com.labellens.label_lens_backend.extraction.ExtractionService;
import com.labellens.label_lens_backend.extraction.ImageProcessing;
import com.labellens.label_lens_backend.extraction.LabelExtraction;
import com.labellens.label_lens_backend.products.AlternativeProductService;
import com.labellens.label_lens_backend.products.AlternativesResult;
import com.labellens.label_lens_backend.products.ProductDatabaseClient;
import com.labellens.label_lens_backend.products.VerifiedProduct;
import com.labellens.label_lens_backend.profile.ProfileContext;
import com.labellens.label_lens_backend.profile.ProfileContextBuilder;
import com.labellens.label_lens_backend.profile.ProfileService;
import com.labellens.label_lens_backend.profile.UserProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.awt.image.BufferedImage;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class ScanService {

    private static final Logger log = LoggerFactory.getLogger(ScanService.class);
    private static final Set<String> AUDIENCES = Set.of("adult", "kids", "elder");
    private static final Map<String, String> AUDIENCE_LABELS = Map.of(
            "adult", "adult", "kids", "child", "elder", "older adult");

    private final ScanHistoryRepository scans;
    private final AppUserRepository users;
    private final ProfileService profileService;
    private final ProfileContextBuilder profileContextBuilder;
    private final AnalysisService analysisService;
    private final ExtractionService extractionService;
    private final AnalysisRateLimiter rateLimiter;
    private final ProductDatabaseClient productDatabase;
    private final AlternativeProductService alternativeService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final StringListConverter listConverter = new StringListConverter();

    public ScanService(ScanHistoryRepository scans, AppUserRepository users, ProfileService profileService,
                       ProfileContextBuilder profileContextBuilder, AnalysisService analysisService,
                       ExtractionService extractionService, AnalysisRateLimiter rateLimiter,
                       ProductDatabaseClient productDatabase, AlternativeProductService alternativeService,
                       ObjectMapper objectMapper, Clock clock) {
        this.scans = scans;
        this.users = users;
        this.profileService = profileService;
        this.profileContextBuilder = profileContextBuilder;
        this.analysisService = analysisService;
        this.extractionService = extractionService;
        this.rateLimiter = rateLimiter;
        this.productDatabase = productDatabase;
        this.alternativeService = alternativeService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Verified, sanitised request data. */
    private record LabelText(String productName, String ingredients, String other, String nutrition, String allergens,
                             String warnings, String manufacturer) {
    }

    /**
     * Runs the analysis stage. Order: validate everything (free) -> take the rate-limit slot -> LLM -> save.
     * No database transaction is held while the LLM call is in progress.
     */
    public ScanDtos.ScanDetail analyze(Long userId, AnalyzeRequest request) {
        ProductCategory category = ProductCategory.from(request.category());
        String audience = TextUtils.isBlank(request.audience()) ? "adult" : request.audience().strip().toLowerCase(Locale.ROOT);
        if (!AUDIENCES.contains(audience)) {
            throw ApiException.badRequest("INVALID_AUDIENCE", "Audience must be adult, kids or elder.");
        }
        LabelText label = new LabelText(
                InputSanitizer.clean(request.productName()),
                InputSanitizer.clean(request.ingredientsText()),
                InputSanitizer.clean(request.otherLabelText()),
                InputSanitizer.clean(request.nutritionText()),
                InputSanitizer.clean(request.allergenText()),
                InputSanitizer.clean(request.warningsText()),
                InputSanitizer.clean(request.manufacturerText()));
        if (label.ingredients() == null) {
            throw ApiException.badRequest("INGREDIENTS_REQUIRED",
                    "The ingredient text is empty. Scan the label again or type the ingredients.");
        }
        TextQuality quality = TextQuality.assess(label.ingredients());
        if (quality.letterCount() < 3) {
            throw ApiException.badRequest("INGREDIENTS_REQUIRED",
                    "The ingredient text is empty or unreadable. Scan the label again or type the ingredients.");
        }
        if (quality.likelyGarbled() && !request.qualityAcknowledged()) {
            throw ApiException.unprocessable("TEXT_QUALITY_LOW",
                    "The ingredient text looks garbled, which usually means the label was misread. Correct it, "
                            + "or confirm that it is accurate before analysing.");
        }

        // Uploads must belong to this user and still be valid; the extraction method comes from them, not the client.
        List<LabelExtraction> extractions = new ArrayList<>();
        for (String id : request.extractionIdsOrEmpty()) {
            extractions.add(extractionService.requireOwned(userId, id));
        }
        String textSource = textSource(extractions, request.textSource());
        Integer ocrConfidence = extractions.stream()
                .filter(e -> "label".equals(e.getRole()) && "ocr".equals(e.getMethod()) && e.getOcrConfidence() != null)
                .map(e -> (int) Math.round(e.getOcrConfidence())).findFirst().orElse(null);

        UserProfile profile = profileService.getOrCreate(userId);
        ProfileContext profileContext = profileContextBuilder.build(profile, category);
        VerifiedProduct databaseRecord = lookupDatabase(request.barcode(), category);

        Map<String, Object> product = new LinkedHashMap<>();
        product.put("nameEnteredByUser", label.productName());
        product.put("category", category.label());
        product.put("intendedUser", AUDIENCE_LABELS.get(audience));
        product.put("extractionMethod", switch (textSource) {
            case "ocr" -> "ocr";
            case "vision" -> "ai_vision";
            case "database" -> "product_database";
            default -> "typed_by_user";
        });
        product.put("ocrConfidencePercent", ocrConfidence);
        product.put("ingredientText", label.ingredients());
        product.put("nutritionText", label.nutrition());
        product.put("allergenStatement", label.allergens());
        product.put("warnings", label.warnings());
        product.put("manufacturer", label.manufacturer());
        product.put("otherLabelText", label.other());
        product.put("userConfirmedLowQualityText", quality.likelyGarbled() && request.qualityAcknowledged());

        Map<String, Object> input = new LinkedHashMap<>();
        input.put("product", product);
        input.put("productDatabaseRecord", databaseRecord == null ? null : databaseSummary(databaseRecord));
        input.put("userProfile", profileContext.hasPreferences() ? profileContext.promptData() : null);
        input.put("disposalRegion", profileContext.region());

        String evidenceOther = joinNonBlank(label.other(), label.allergens(), label.warnings(), label.manufacturer(),
                label.nutrition());
        AnalysisResponseParser.Evidence evidence = new AnalysisResponseParser.Evidence(label.ingredients(), evidenceOther,
                label.productName(), false, databaseRecord == null ? null : databaseRecord.evidenceText(),
                profileContext.hasPreferences());

        // Everything above is validation and local work; only now is the user's analysis slot consumed.
        AnalysisRateLimiter.Permit permit = rateLimiter.acquire(userId);
        AnalysisService.AnalysisOutcome outcome;
        try {
            outcome = analysisService.analyze(new AnalysisService.AnalysisInput(input, evidence, profileContext));
        } catch (ApiException e) {
            long wait = rateLimiter.onFailure(permit);
            Long retryAfter = e.getRetryAfterSeconds() == null ? (wait > 0 ? wait : null)
                    : Math.max(e.getRetryAfterSeconds(), wait);
            throw new ApiException(e.getStatus(), e.getCode(), e.getMessage(), retryAfter, e);
        } catch (RuntimeException e) {
            rateLimiter.onFailure(permit);
            throw e;
        }

        ScanDtos.ScanDetail saved = save(userId, request, category, audience, label, textSource, ocrConfidence,
                extractions, profileContext, outcome);
        extractionService.markUsed(extractions, saved.id());
        return saved;
    }

    private ScanDtos.ScanDetail save(Long userId, AnalyzeRequest request, ProductCategory category, String audience,
                                     LabelText label, String textSource, Integer ocrConfidence,
                                     List<LabelExtraction> extractions, ProfileContext profileContext,
                                     AnalysisService.AnalysisOutcome outcome) {
        AnalysisResult analysis = outcome.result();
        ScanHistory scan = new ScanHistory();
        scan.setUser(users.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Your session is no longer valid.")));
        String name = Optional.ofNullable(label.productName())
                .or(() -> Optional.ofNullable(analysis.productName()))
                .or(() -> Optional.ofNullable(analysis.productType()).map(t -> "Unnamed " + t))
                .orElse("Unnamed product");
        scan.setProductName(TextUtils.truncate(name, 150));
        scan.setAudience(audience);
        scan.setCategory(category.value());
        scan.setIngredientsText(label.ingredients());
        scan.setOtherLabelText(label.other());
        scan.setNutritionText(label.nutrition());
        scan.setAllergenText(label.allergens());
        scan.setWarningsText(label.warnings());
        scan.setManufacturerText(label.manufacturer());
        scan.setBarcode(TextUtils.trimToNull(request.barcode()));
        scan.setTextSource(textSource);
        scan.setExtractionMethod(textSource);
        scan.setRawExtractedText(rawExtractedText(extractions));
        scan.setOcrConfidence(ocrConfidence);
        applyImages(scan, extractions);
        scan.setAnalysisJson(objectMapper.writeValueAsString(analysis));
        scan.setSuitabilityStatus(analysis.userSuitability().status());
        scan.setHarmfulCount(analysis.harmfulIngredients().size());
        scan.setConcernCount(analysis.ingredientsOfConcern().size());
        scan.setProfileFieldsUsed(listConverter.convertToDatabaseColumn(profileContext.fieldsUsed()));
        scan.setModelUsed(outcome.model());
        scan.setLlmProvider(outcome.provider());
        scan.setLlmFallbackUsed(outcome.fallbackUsed());
        scan.setSchemaVersion(AnalysisResult.SCHEMA_VERSION);
        Instant now = clock.instant();
        scan.setScannedAt(LocalDateTime.ofInstant(now, ZoneOffset.UTC));
        scan.setCreatedAt(now);
        return toDetail(scans.save(scan));
    }

    /** Display image and thumbnail are produced server-side from the validated upload (metadata stripped). */
    private void applyImages(ScanHistory scan, List<LabelExtraction> extractions) {
        Optional<LabelExtraction> source = extractions.stream().filter(e -> "label".equals(e.getRole())).findFirst()
                .or(() -> extractions.stream().findFirst());
        if (source.isEmpty() || source.get().getImageJpeg() == null) {
            return;
        }
        try {
            BufferedImage image = ImageProcessing.decode(source.get().getImageJpeg());
            scan.setImageData(ImageProcessing.toDataUrl(ImageProcessing.toJpeg(image, 900, 0.75f)));
            scan.setThumbnailData(ImageProcessing.toDataUrl(ImageProcessing.toJpeg(image, 240, 0.7f)));
        } catch (RuntimeException e) {
            log.warn("Could not create display images for scan: {}", e.getMessage());
        }
    }

    private static String textSource(List<LabelExtraction> extractions, String requested) {
        if (extractions.stream().anyMatch(e -> "vision".equals(e.getMethod()))) {
            return "vision";
        }
        if (!extractions.isEmpty()) {
            return "ocr";
        }
        return "database".equals(requested) ? "database" : "manual";
    }

    private static String rawExtractedText(List<LabelExtraction> extractions) {
        List<String> parts = new ArrayList<>();
        for (LabelExtraction e : extractions) {
            String text = "ocr".equals(e.getMethod()) ? e.getOcrText()
                    : joinNonBlank(e.getProductName(), e.getIngredientsText(), e.getNutritionText(), e.getAllergenText(),
                    e.getWarningsText(), e.getManufacturerText(), e.getOtherText());
            if (text != null) {
                parts.add("[" + e.getRole() + " photo, " + e.getMethod() + "]\n" + text);
            }
        }
        return parts.isEmpty() ? null : String.join("\n\n", parts);
    }

    private VerifiedProduct lookupDatabase(String rawBarcode, ProductCategory category) {
        String barcode = TextUtils.trimToNull(rawBarcode);
        if (barcode == null || !productDatabase.isEnabled() || !ProductDatabaseClient.supports(category)) {
            return null;
        }
        try {
            return productDatabase.lookupBarcode(barcode, category).orElse(null);
        } catch (ApiException e) {
            log.info("Barcode lookup skipped: {}", e.getMessage());
            return null;
        }
    }

    @Transactional(readOnly = true)
    public List<ScanDtos.ScanSummary> list(Long userId) {
        return scans.findAllForUser(userId).stream().map(this::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public ScanDtos.ScanStats stats(Long userId) {
        List<ScanHistory> all = scans.findAllForUser(userId);
        long notSuitable = all.stream().filter(s -> "not_suitable".equals(s.getSuitabilityStatus())).count();
        long caution = all.stream().filter(s -> "caution".equals(s.getSuitabilityStatus())).count();
        long flagged = all.stream().filter(s -> s.getHarmfulCount() != null && s.getHarmfulCount() > 0).count();
        return new ScanDtos.ScanStats(all.size(), notSuitable, caution, flagged);
    }

    @Transactional(readOnly = true)
    public ScanDtos.ScanDetail get(Long userId, Long scanId) {
        return toDetail(require(userId, scanId));
    }

    @Transactional
    public void delete(Long userId, Long scanId) {
        scans.delete(require(userId, scanId));
    }

    @Transactional
    public int deleteAll(Long userId) {
        return scans.deleteAllForUser(userId);
    }

    /** Looks up verified alternatives and stores them with the scan (unless the lookup failed). */
    public AlternativesResult alternatives(Long userId, Long scanId, boolean refresh) {
        ScanHistory scan = scans.findByIdAndUserId(scanId, userId)
                .orElseThrow(() -> ApiException.notFound("Scan not found."));
        if (!refresh && scan.getAlternativesJson() != null) {
            return readAlternatives(scan.getAlternativesJson());
        }
        AnalysisResult analysis = readAnalysis(scan);
        UserProfile profile = profileService.getOrCreate(userId);
        AlternativesResult result = alternativeService.find(new AlternativeProductService.Request(
                ProductCategory.from(scan.getCategory()), analysis, scan.getIngredientsText(), scan.getProductName(),
                scan.getBarcode(), profile));
        if (!"unavailable".equals(result.status())) {
            scans.findById(scanId).ifPresent(entity -> {
                entity.setAlternativesJson(objectMapper.writeValueAsString(result));
                scans.save(entity);
            });
        }
        return result;
    }

    private ScanHistory require(Long userId, Long scanId) {
        ScanHistory scan = scans.findByIdAndUserId(scanId, userId)
                .orElseThrow(() -> ApiException.notFound("Scan not found."));
        if (scan.getSchemaVersion() == null) {
            throw ApiException.notFound("Scan not found.");
        }
        return scan;
    }

    private ScanDtos.ScanSummary toSummary(ScanHistory scan) {
        ProductCategory category = safeCategory(scan.getCategory());
        return new ScanDtos.ScanSummary(scan.getId(), scan.getProductName(), category.value(), category.label(),
                scannedAt(scan), scan.getThumbnailData(), scan.getSuitabilityStatus(), scan.getHarmfulCount(),
                scan.getConcernCount());
    }

    private ScanDtos.ScanDetail toDetail(ScanHistory scan) {
        ProductCategory category = safeCategory(scan.getCategory());
        String method = scan.getExtractionMethod() != null ? scan.getExtractionMethod() : scan.getTextSource();
        return new ScanDtos.ScanDetail(scan.getId(), scan.getProductName(), category.value(), category.label(),
                scan.getAudience(), scannedAt(scan), scan.getImageData(), scan.getIngredientsText(),
                scan.getOtherLabelText(), scan.getBarcode(), scan.getTextSource(), scan.getOcrConfidence(),
                listConverter.convertToEntityAttribute(scan.getProfileFieldsUsed()), scan.getModelUsed(),
                new ScanDtos.LabelInformation(scan.getIngredientsText(), scan.getNutritionText(), scan.getAllergenText(),
                        scan.getWarningsText(), scan.getManufacturerText(), scan.getOtherLabelText(), method),
                new ScanDtos.Processing(method, scan.getOcrConfidence(), scan.getLlmProvider(), scan.getModelUsed(),
                        Boolean.TRUE.equals(scan.getLlmFallbackUsed())),
                readAnalysis(scan),
                scan.getAlternativesJson() == null ? null : readAlternatives(scan.getAlternativesJson()));
    }

    private AnalysisResult readAnalysis(ScanHistory scan) {
        try {
            return objectMapper.readValue(scan.getAnalysisJson(), AnalysisResult.class);
        } catch (JacksonException | IllegalArgumentException e) {
            log.error("Stored analysis for scan {} could not be read", scan.getId(), e);
            throw ApiException.unprocessable("STORED_ANALYSIS_UNREADABLE",
                    "This saved analysis could not be read. Please scan the product again.");
        }
    }

    private AlternativesResult readAlternatives(String json) {
        try {
            return objectMapper.readValue(json, AlternativesResult.class);
        } catch (JacksonException e) {
            return null;
        }
    }

    private static Instant scannedAt(ScanHistory scan) {
        if (scan.getCreatedAt() != null) {
            return scan.getCreatedAt();
        }
        return scan.getScannedAt().atZone(ZoneId.systemDefault()).toInstant();
    }

    private static ProductCategory safeCategory(String value) {
        try {
            return ProductCategory.from(value);
        } catch (ApiException e) {
            return ProductCategory.OTHER;
        }
    }

    private static String joinNonBlank(String... values) {
        List<String> parts = new ArrayList<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                parts.add(value);
            }
        }
        return parts.isEmpty() ? null : String.join("\n", parts);
    }

    private static Map<String, Object> databaseSummary(VerifiedProduct record) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("source", record.sourceName());
        summary.put("name", record.name());
        summary.put("brand", record.brand());
        summary.put("labels", record.labels());
        summary.put("packaging", record.packaging());
        return summary;
    }
}
