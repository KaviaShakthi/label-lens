package com.labellens.label_lens_backend.extraction;

import com.labellens.label_lens_backend.ai.AnalysisResponseParser;
import com.labellens.label_lens_backend.ai.MalformedAiResponseException;
import com.labellens.label_lens_backend.ai.llm.LlmImage;
import com.labellens.label_lens_backend.ai.llm.LlmRequest;
import com.labellens.label_lens_backend.ai.llm.LlmResponse;
import com.labellens.label_lens_backend.ai.llm.LlmRouter;
import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.common.TextUtils;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Set;

/**
 * Fallback extraction used only when OCR fails: sends the image to a vision-capable model
 * (never to a text-only model) and asks for a verbatim transcription of the label.
 */
@Service
public class VisionExtractionService {

    static final String PROMPT = """
            You transcribe product-label photos for a label-analysis app. Copy text exactly as printed. Do not \
            correct spelling, complete cut-off words, translate, summarise or add anything that is not visible. \
            Replace any unreadable word with [?]. Do not guess ingredients or nutrition values. If the ingredient \
            list is cut off, blurred or partly hidden, say so in issues.
            Return one JSON object:
            {"productName": string|null, "ingredientsText": string|null (ingredient list exactly as printed, \
            including its heading), "nutritionText": string|null (nutrition table as plain lines), \
            "allergenText": string|null (allergy advice / contains / may contain statements), \
            "warningsText": string|null, "manufacturerText": string|null (manufacturer, marketer, address, \
            country of origin), "otherText": string|null (claims, directions, packaging/recycling markings), \
            "legibility": "good"|"partial"|"poor"|"none", "issues": [string]}""";

    private static final Set<String> LEGIBILITY = Set.of("good", "partial", "poor", "none");

    private final LlmRouter router;
    private final AnalysisResponseParser jsonReader;

    public VisionExtractionService(LlmRouter router, AnalysisResponseParser jsonReader) {
        this.router = router;
        this.jsonReader = jsonReader;
    }

    /**
     * @param temporaryFailure the AI providers were rate-limited, unavailable or timed out, so the photo itself
     *                         may be fine and the same upload can be retried later
     */
    public record VisionResult(boolean success, LabelFields fields, String legibility, List<String> issues,
                               String provider, String model, String failureReason, Long retryAfterSeconds,
                               boolean temporaryFailure) {

        static VisionResult failed(String reason, String provider, String model, Long retryAfter) {
            return new VisionResult(false, LabelFields.empty(), "none", List.of(), provider, model, reason, retryAfter,
                    false);
        }

        static VisionResult unavailable(String reason, Long retryAfter) {
            return new VisionResult(false, LabelFields.empty(), "none", List.of(), null, null, reason, retryAfter, true);
        }
    }

    public boolean available() {
        return router.visionAvailable();
    }

    public VisionResult extract(byte[] jpeg) {
        LlmResponse response;
        try {
            response = router.complete(new LlmRequest("vision-extraction", PROMPT,
                    "Transcribe the text on this product label.", List.of(new LlmImage("image/jpeg", jpeg)), 2000, 0.0));
        } catch (ApiException e) {
            int status = e.getStatus().value();
            boolean temporary = status == 429 || status == 502 || status == 503 || status == 504;
            return temporary ? VisionResult.unavailable(e.getMessage(), e.getRetryAfterSeconds())
                    : VisionResult.failed(e.getMessage(), null, null, e.getRetryAfterSeconds());
        }
        JsonNode root;
        try {
            root = jsonReader.readObject(response.content());
        } catch (MalformedAiResponseException e) {
            return VisionResult.failed("The AI image reader returned an unreadable response.", response.provider(),
                    response.model(), null);
        }
        LabelFields fields = new LabelFields(
                limit(raw(root, "productName"), 255),
                limit(raw(root, "ingredientsText"), 8000),
                limit(raw(root, "nutritionText"), 4000),
                limit(raw(root, "allergenText"), 2000),
                limit(raw(root, "warningsText"), 3000),
                limit(raw(root, "manufacturerText"), 2000),
                limit(raw(root, "otherText"), 6000));
        String legibility = AnalysisResponseParser.enumValue(root, "legibility", LEGIBILITY, "partial");
        List<String> issues = AnalysisResponseParser.stringList(root.path("issues"));
        if (!fields.hasAnyText() || "none".equals(legibility)) {
            return VisionResult.failed("The AI image reader could not find readable label text.", response.provider(),
                    response.model(), null);
        }
        return new VisionResult(true, fields, legibility, issues, response.provider(), response.model(), null, null,
                false);
    }

    private static String raw(JsonNode root, String field) {
        JsonNode node = root.path(field);
        if (!node.isString()) {
            return null;
        }
        String value = TextUtils.trimToNull(node.stringValue());
        return value == null || value.equalsIgnoreCase("null") ? null : value;
    }

    private static String limit(String value, int max) {
        return TextUtils.truncate(value, max);
    }
}
