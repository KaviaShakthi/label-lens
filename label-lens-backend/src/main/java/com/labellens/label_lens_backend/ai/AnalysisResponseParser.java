package com.labellens.label_lens_backend.ai;

import com.labellens.label_lens_backend.ai.AnalysisResult.AlternativeSearch;
import com.labellens.label_lens_backend.ai.AnalysisResult.ConcernIngredient;
import com.labellens.label_lens_backend.ai.AnalysisResult.ConfidenceAndEvidence;
import com.labellens.label_lens_backend.ai.AnalysisResult.GoodIngredient;
import com.labellens.label_lens_backend.ai.AnalysisResult.HarmfulIngredient;
import com.labellens.label_lens_backend.ai.AnalysisResult.MarketingClaim;
import com.labellens.label_lens_backend.ai.AnalysisResult.PackagingComponent;
import com.labellens.label_lens_backend.ai.AnalysisResult.PackagingDisposal;
import com.labellens.label_lens_backend.ai.AnalysisResult.RecyclingSymbol;
import com.labellens.label_lens_backend.ai.AnalysisResult.SuitabilityConflict;
import com.labellens.label_lens_backend.ai.AnalysisResult.UserSuitability;
import com.labellens.label_lens_backend.common.TextUtils;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Converts raw AI output into a validated {@link AnalysisResult}.
 * <ul>
 *     <li>Extracts the JSON object (tolerates code fences and reasoning blocks).</li>
 *     <li>Coerces types, normalises enum values and caps list/field sizes.</li>
 *     <li>Fills missing sections with safe defaults and records which ones were missing.</li>
 *     <li>Drops ingredients, claims and packaging evidence that do not appear in the supplied evidence.</li>
 * </ul>
 * Throws {@link MalformedAiResponseException} when the output is not usable at all.
 */
@Component
public class AnalysisResponseParser {

    private static final Pattern THINK_BLOCK = Pattern.compile("(?is)<think>.*?</think>");
    private static final int MAX_TEXT = 700;
    private static final int MAX_ITEMS = 12;

    private static final Set<String> EVIDENCE_LEVELS = Set.of("established", "limited", "context_dependent");
    private static final Set<String> DEPENDS_ON = Set.of(
            "concentration", "exposure", "individual_sensitivity", "source_or_processing", "amount_consumed");
    private static final Set<String> CLAIM_SOURCES = Set.of("label_text", "image", "product_database");
    private static final Set<String> CLAIM_ASSESSMENTS = Set.of(
            "supported", "partially_supported", "unverifiable", "potentially_misleading", "contradicted");
    private static final Set<String> STATUSES = Set.of("suitable", "caution", "not_suitable", "insufficient_information");
    private static final Set<String> CONFLICT_TYPES = Set.of(
            "allergy", "sensitivity", "dietary", "preference", "health_consideration", "avoid_list");
    private static final Set<String> RECYCLABILITY = Set.of("technically_recyclable", "limited", "not_recyclable", "unknown");
    private static final Set<String> CONFIDENCE = Set.of("high", "medium", "low");
    private static final Set<String> COMPLETENESS = Set.of("complete", "possibly_incomplete", "incomplete", "unknown");

    private static final Map<String, String> STATUS_ALIASES = Map.of(
            "suitable_based_on_available_information", "suitable",
            "caution_recommended", "caution",
            "not_suitable_based_on_a_reported_allergy_or_preference", "not_suitable",
            "unsuitable", "not_suitable",
            "insufficient", "insufficient_information",
            "unknown", "insufficient_information");

    /** Internal prompt field names the model sometimes quotes; shown to users in plain words instead. */
    private static final Map<String, String> FIELD_NAMES = Map.ofEntries(
            Map.entry("foodAllergies", "food allergies"),
            Map.entry("ingredientAllergies", "ingredient allergies"),
            Map.entry("skinSensitivities", "skin sensitivities"),
            Map.entry("otherSensitivities", "other sensitivities"),
            Map.entry("dietaryRestrictions", "dietary restrictions"),
            Map.entry("dietaryPreferences", "dietary preferences"),
            Map.entry("currentDietPlan", "current diet plan"),
            Map.entry("userReportedHealthConsiderations", "health considerations"),
            Map.entry("preferredIngredients", "preferred ingredients"),
            Map.entry("ingredientsToAvoid", "ingredients to avoid"),
            Map.entry("productPreferences", "product preferences"),
            Map.entry("prefersOrganic", "organic preference"),
            Map.entry("prefersCrueltyFree", "cruelty-free preference"),
            Map.entry("prefersFragranceFree", "fragrance-free preference"),
            Map.entry("additionalNotes", "your notes"),
            Map.entry("ageGroup", "age group"),
            Map.entry("userProfile", "your profile"),
            Map.entry("ingredientText", "ingredient list"),
            Map.entry("otherLabelText", "label text"),
            Map.entry("productDatabaseRecord", "product database record"));
    private static final Pattern FIELD_NAME_PATTERN = Pattern.compile(
            "['\"`]?\\b(" + String.join("|", FIELD_NAMES.keySet()) + ")\\b['\"`]?");

    private final ObjectMapper objectMapper;

    public AnalysisResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Evidence available for grounding checks. */
    public record Evidence(String ingredientsText, String otherLabelText, String userProductName,
                           boolean imagesAttached, String databaseText, boolean profileProvided) {
    }

    public AnalysisResult parse(String raw, Evidence evidence, String model) {
        JsonNode root = readObject(raw);

        List<String> missing = new ArrayList<>();
        List<String> limitations = new ArrayList<>();
        int[] removed = {0};

        boolean hasCore = present(root, "overallSummary") || present(root, "summary")
                || present(root, "harmfulIngredients") || present(root, "goodIngredients")
                || present(root, "ingredientsOfConcern");
        if (!hasCore) {
            throw new MalformedAiResponseException("the JSON did not contain any analysis sections");
        }

        EvidenceMatcher ingredientEvidence = new EvidenceMatcher(evidence.ingredientsText(), evidence.otherLabelText());
        EvidenceMatcher labelEvidence = new EvidenceMatcher(evidence.ingredientsText(), evidence.otherLabelText(),
                evidence.userProductName());
        EvidenceMatcher databaseEvidence = new EvidenceMatcher(evidence.databaseText());

        String summary = text(root, "overallSummary");
        if (summary == null) {
            summary = text(root, "summary");
        }
        if (summary == null) {
            missing.add("overallSummary");
            summary = "The AI did not return an overall summary. Review the sections below.";
        }

        List<HarmfulIngredient> harmful = list(root, "harmfulIngredients", missing, node -> {
            String name = text(node, "name");
            if (name == null) {
                return null;
            }
            if (!ingredientEvidence.contains(name)) {
                removed[0]++;
                return null;
            }
            return new HarmfulIngredient(name,
                    text(node, "plainExplanation"),
                    textOr(node, "reason", "No reason was provided."),
                    text(node, "concerns"),
                    text(node, "exposureNotes"),
                    enumValue(node, "evidenceLevel", EVIDENCE_LEVELS, "limited"),
                    bool(node, "allergyConflict"),
                    text(node, "allergyConflictNote"),
                    text(node, "evidence"));
        });

        List<GoodIngredient> good = list(root, "goodIngredients", missing, node -> {
            String name = text(node, "name");
            if (name == null) {
                return null;
            }
            if (!ingredientEvidence.contains(name)) {
                removed[0]++;
                return null;
            }
            return new GoodIngredient(name, text(node, "plainExplanation"),
                    textOr(node, "purpose", "Purpose not stated."), text(node, "benefits"),
                    text(node, "whyIncluded"), text(node, "limitations"));
        });

        Set<String> harmfulNames = new LinkedHashSet<>();
        harmful.forEach(h -> harmfulNames.add(TextUtils.normalize(h.name())));
        List<ConcernIngredient> concerns = list(root, "ingredientsOfConcern", missing, node -> {
            String name = text(node, "name");
            if (name == null || harmfulNames.contains(TextUtils.normalize(name))) {
                return null;
            }
            if (!ingredientEvidence.contains(name)) {
                removed[0]++;
                return null;
            }
            return new ConcernIngredient(name, text(node, "plainExplanation"),
                    textOr(node, "whyContextNeeded", "More context is needed to judge this ingredient."),
                    text(node, "missingInformation"),
                    enumList(node.path("dependsOn"), DEPENDS_ON));
        });

        List<MarketingClaim> claims = list(root, "greenwashingAnalysis", missing, node -> {
            String claim = text(node, "claim");
            if (claim == null) {
                return null;
            }
            String source = groundSource(enumValue(node, "source", CLAIM_SOURCES, "label_text"), claim,
                    labelEvidence, databaseEvidence, evidence.imagesAttached());
            if (source == null) {
                removed[0]++;
                return null;
            }
            return new MarketingClaim(claim, source,
                    enumValue(node, "assessment", CLAIM_ASSESSMENTS, "unverifiable"),
                    textOr(node, "explanation", "No explanation was provided."),
                    text(node, "evidenceNeeded"));
        });

        UserSuitability suitability = parseSuitability(root.path("userSuitability"), missing, evidence);
        AlternativeSearch alternativeSearch = parseAlternativeSearch(root, evidence);
        PackagingDisposal packaging = parsePackaging(root.path("packagingDisposal"), missing, labelEvidence,
                databaseEvidence, evidence.imagesAttached(), removed);

        limitations.addAll(stringList(root.path("limitations")));
        if (removed[0] > 0) {
            limitations.add(removed[0] + " item(s) suggested by the AI were removed because they could not be "
                    + "matched to the label text or supplied evidence.");
        }
        if (!missing.isEmpty()) {
            limitations.add("The AI response was incomplete; these sections were not provided: "
                    + String.join(", ", missing) + ".");
        }

        JsonNode confidence = root.path("confidenceAndEvidence");
        ConfidenceAndEvidence confidenceAndEvidence = new ConfidenceAndEvidence(
                enumValue(confidence, "overallConfidence", CONFIDENCE, missing.isEmpty() ? "medium" : "low"),
                enumValue(confidence, "ingredientListCompleteness", COMPLETENESS, "unknown"),
                stringList(confidence.path("basis")),
                text(confidence, "notes"),
                TextUtils.splitIngredients(evidence.ingredientsText()).size(),
                removed[0],
                List.copyOf(missing),
                model);

        String productName = text(root, "productName");
        if (productName != null && !"unknown".equalsIgnoreCase(productName)
                && !(labelEvidence.contains(productName) || databaseEvidence.contains(productName)
                || evidence.imagesAttached())) {
            productName = null;
        }
        if (productName != null && "unknown".equalsIgnoreCase(productName)) {
            productName = null;
        }

        return new AnalysisResult(
                AnalysisResult.SCHEMA_VERSION,
                productName,
                text(root, "productType"),
                summary,
                harmful,
                good,
                concerns,
                claims,
                suitability,
                alternativeSearch,
                packaging,
                TextUtils.cleanList(limitations, MAX_ITEMS + 4, MAX_TEXT),
                confidenceAndEvidence);
    }

    // ------------------------------------------------------------------ sections

    private UserSuitability parseSuitability(JsonNode node, List<String> missing, Evidence evidence) {
        if (!node.isObject()) {
            missing.add("userSuitability");
        }
        List<SuitabilityConflict> conflicts = new ArrayList<>();
        for (JsonNode item : arrayOf(node.path("conflicts"))) {
            String ingredient = text(item, "ingredient");
            String profileItem = text(item, "profileItem");
            if (ingredient == null && profileItem == null) {
                continue;
            }
            conflicts.add(new SuitabilityConflict(ingredient, profileItem,
                    enumValue(item, "type", CONFLICT_TYPES, "preference"),
                    textOr(item, "explanation", "This conflicts with your profile."), "ai"));
        }
        String status = enumValue(node, "status", STATUSES, "insufficient_information");
        return new UserSuitability(
                status,
                text(node, "headline"),
                textOr(node, "summary", "No personalised explanation was provided."),
                stringList(node.path("matches")),
                cap(conflicts),
                stringList(node.path("allergensPresent")),
                stringList(node.path("concerns")),
                stringList(node.path("missingInformation")),
                evidence.profileProvided(),
                new ArrayList<>());
    }

    private AlternativeSearch parseAlternativeSearch(JsonNode root, Evidence evidence) {
        JsonNode node = root.path("alternativeSearch");
        String terms = text(node, "searchTerms");
        if (terms == null) {
            terms = text(root, "productType");
        }
        if (terms != null) {
            terms = TextUtils.truncate(terms.replaceAll("[^\\p{L}\\p{N} '&-]", " ").replaceAll("\\s+", " ").strip(), 60);
        }
        return new AlternativeSearch(terms, text(node, "productCategory"), stringList(node.path("desiredAttributes")));
    }

    private PackagingDisposal parsePackaging(JsonNode node, List<String> missing, EvidenceMatcher labelEvidence,
                                             EvidenceMatcher databaseEvidence, boolean imagesAttached, int[] removed) {
        if (!node.isObject()) {
            missing.add("packagingDisposal");
        }
        List<PackagingComponent> components = new ArrayList<>();
        for (JsonNode item : arrayOf(node.path("components"))) {
            String material = text(item, "material");
            String evidenceText = text(item, "evidence");
            if (material == null || evidenceText == null) {
                removed[0]++;
                continue;
            }
            String source = groundSource(enumValue(item, "evidenceSource", CLAIM_SOURCES, "label_text"),
                    evidenceText, labelEvidence, databaseEvidence, imagesAttached);
            if (source == null) {
                removed[0]++;
                continue;
            }
            components.add(new PackagingComponent(textOr(item, "component", "Packaging"), material,
                    text(item, "plasticCode"), enumValue(item, "recyclability", RECYCLABILITY, "unknown"),
                    evidenceText, source));
        }
        List<RecyclingSymbol> symbols = new ArrayList<>();
        for (JsonNode item : arrayOf(node.path("recyclingSymbols"))) {
            String symbol = text(item, "symbol");
            if (symbol != null) {
                symbols.add(new RecyclingSymbol(symbol, textOr(item, "meaning", "Meaning not provided.")));
            }
        }
        boolean identified = !components.isEmpty();
        List<String> moreInfo = new ArrayList<>(stringList(node.path("moreInfoNeeded")));
        if (!identified && moreInfo.isEmpty()) {
            moreInfo.add("A clear photo of the recycling symbol, resin code or material marking on the packaging.");
            moreInfo.add("Your local council or waste-service recycling guidelines.");
        }
        String local = text(node, "localAcceptance");
        if (local == null) {
            local = "Local acceptance varies. Check your local council or waste-service guidelines.";
        }
        return new PackagingDisposal(
                identified,
                cap(components),
                cap(symbols),
                identified ? stringList(node.path("steps")) : stringList(node.path("steps")).stream().limit(4).toList(),
                identified ? textOr(node, "technicalRecyclability", "Not determined.")
                        : "The packaging material could not be identified from the available information.",
                local,
                text(node, "specialDisposal"),
                TextUtils.cleanList(moreInfo, 6, MAX_TEXT));
    }

    /** Returns the verified source of a quoted claim/evidence, or null when it cannot be grounded. */
    private static String groundSource(String claimedSource, String quote, EvidenceMatcher label,
                                       EvidenceMatcher database, boolean imagesAttached) {
        if (label.contains(quote)) {
            return "label_text";
        }
        if (database.contains(quote)) {
            return "product_database";
        }
        if (imagesAttached && "image".equals(claimedSource)) {
            return "image";
        }
        if (imagesAttached && "label_text".equals(claimedSource)) {
            // The model may have read it from the photo rather than the OCR text.
            return "image";
        }
        return null;
    }

    // ------------------------------------------------------------------ JSON helpers

    public JsonNode readObject(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new MalformedAiResponseException("the response was empty");
        }
        String cleaned = THINK_BLOCK.matcher(raw).replaceAll("").strip();
        cleaned = cleaned.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new MalformedAiResponseException("the response did not contain a JSON object");
        }
        try {
            JsonNode node = objectMapper.readTree(cleaned.substring(start, end + 1));
            if (node == null || !node.isObject()) {
                throw new MalformedAiResponseException("the JSON was not an object");
            }
            return node;
        } catch (JacksonException e) {
            throw new MalformedAiResponseException("the JSON was invalid or cut off");
        }
    }

    private static boolean present(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return !value.isMissingNode() && !value.isNull();
    }

    private <T> List<T> list(JsonNode root, String field, List<String> missing, Function<JsonNode, T> mapper) {
        JsonNode node = root.path(field);
        if (node.isMissingNode() || node.isNull()) {
            missing.add(field);
            return new ArrayList<>();
        }
        List<T> result = new ArrayList<>();
        for (JsonNode item : arrayOf(node)) {
            if (!item.isObject()) {
                continue;
            }
            T mapped = mapper.apply(item);
            if (mapped != null && result.size() < MAX_ITEMS) {
                result.add(mapped);
            }
        }
        return result;
    }

    private static List<JsonNode> arrayOf(JsonNode node) {
        List<JsonNode> items = new ArrayList<>();
        if (node.isArray()) {
            node.forEach(items::add);
        } else if (node.isObject()) {
            items.add(node);
        }
        return items;
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        String result = null;
        if (value.isString()) {
            result = value.stringValue();
        } else if (value.isNumber()) {
            result = value.numberValue().toString();
        } else if (value.isBoolean()) {
            result = String.valueOf(value.booleanValue());
        } else if (value.isArray()) {
            List<String> parts = new ArrayList<>();
            value.forEach(item -> {
                if (item.isString() && !item.stringValue().isBlank()) {
                    parts.add(item.stringValue().strip());
                }
            });
            result = parts.isEmpty() ? null : String.join("; ", parts);
        }
        result = TextUtils.trimToNull(result);
        if (result == null || result.equalsIgnoreCase("null") || result.equalsIgnoreCase("n/a")) {
            return null;
        }
        return TextUtils.truncate(SafetyLanguage.soften(humanize(result)), MAX_TEXT);
    }

    static String humanize(String value) {
        return FIELD_NAME_PATTERN.matcher(value).replaceAll(match -> FIELD_NAMES.get(match.group(1)));
    }

    private static String textOr(JsonNode node, String field, String fallback) {
        String value = text(node, field);
        return value == null ? fallback : value;
    }

    private static boolean bool(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isBoolean()) {
            return value.booleanValue();
        }
        return value.isString() && value.stringValue().strip().equalsIgnoreCase("true");
    }

    public static String enumValue(JsonNode node, String field, Set<String> allowed, String fallback) {
        String raw = text(node, field);
        if (raw == null) {
            return fallback;
        }
        String normalized = raw.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", "_").replaceAll("^_|_$", "");
        normalized = STATUS_ALIASES.getOrDefault(normalized, normalized);
        return allowed.contains(normalized) ? normalized : fallback;
    }

    private static List<String> enumList(JsonNode node, Set<String> allowed) {
        List<String> result = new ArrayList<>();
        for (JsonNode item : arrayOf(node)) {
            if (item.isString()) {
                String normalized = item.stringValue().toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", "_")
                        .replaceAll("^_|_$", "");
                if (allowed.contains(normalized) && !result.contains(normalized)) {
                    result.add(normalized);
                }
            }
        }
        if (node.isString()) {
            String normalized = node.stringValue().toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", "_");
            if (allowed.contains(normalized)) {
                result.add(normalized);
            }
        }
        return result;
    }

    public static List<String> stringList(JsonNode node) {
        List<String> values = new ArrayList<>();
        if (node.isString()) {
            values.add(SafetyLanguage.soften(humanize(node.stringValue())));
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                if (item.isString()) {
                    values.add(SafetyLanguage.soften(humanize(item.stringValue())));
                } else if (item.isObject()) {
                    // Tolerate [{"text": "..."}] style items.
                    String value = text(item, "text");
                    if (value == null) {
                        value = text(item, "description");
                    }
                    if (value == null) {
                        value = text(item, "name");
                    }
                    if (value != null) {
                        values.add(value);
                    }
                }
            }
        }
        return TextUtils.cleanList(values, MAX_ITEMS, MAX_TEXT);
    }

    private static <T> List<T> cap(List<T> items) {
        return items.size() <= MAX_ITEMS ? items : new ArrayList<>(items.subList(0, MAX_ITEMS));
    }
}
