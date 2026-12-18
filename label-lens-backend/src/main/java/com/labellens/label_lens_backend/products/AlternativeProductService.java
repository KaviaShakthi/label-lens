package com.labellens.label_lens_backend.products;

import com.labellens.label_lens_backend.ai.AllergenMatcher;
import com.labellens.label_lens_backend.ai.AnalysisResult;
import com.labellens.label_lens_backend.ai.EvidenceMatcher;
import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.common.TextUtils;
import com.labellens.label_lens_backend.products.AlternativesResult.AlternativeProduct;
import com.labellens.label_lens_backend.profile.UserProfile;
import com.labellens.label_lens_backend.scan.ProductCategory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Finds alternatives from a verified product database. The AI only suggests
 * what type of product to search for; every product name, brand, ingredient
 * list and label shown to the user comes from the database record, and every
 * "why it may be a better match" statement is computed from that record.
 */
@Service
public class AlternativeProductService {

    private static final int MAX_RESULTS = 3;
    private static final int CANDIDATES = 40;

    private final ProductDatabaseClient database;
    private final AllergenMatcher allergenMatcher;

    public AlternativeProductService(ProductDatabaseClient database, AllergenMatcher allergenMatcher) {
        this.database = database;
        this.allergenMatcher = allergenMatcher;
    }

    public record Request(
            ProductCategory category,
            AnalysisResult analysis,
            String originalIngredients,
            String originalName,
            String originalBarcode,
            UserProfile profile
    ) {
    }

    public AlternativesResult find(Request request) {
        if (!database.isEnabled()) {
            return result("disabled", "Verified product lookup is turned off on this server.", null, null,
                    List.of(), List.of());
        }
        if (!ProductDatabaseClient.supports(request.category())) {
            return result("unsupported_category", "Label Lens does not have a verified product database for "
                    + request.category().label().toLowerCase(Locale.ROOT) + " products yet, so it cannot suggest "
                    + "alternatives without risking inaccurate information.", null, null, List.of(), List.of());
        }
        String source = ProductDatabaseClient.sourceFor(request.category());
        List<String> queries = searchQueries(request);
        if (queries.isEmpty()) {
            return result("none_found", "There was not enough information about the product type to search for "
                    + "alternatives.", source, null, List.of(), List.of());
        }
        String query = queries.get(0);

        UserProfile profile = request.profile();
        List<String> allergyTerms = new ArrayList<>();
        List<String> avoidTerms = new ArrayList<>();
        Set<String> wantedLabels = new LinkedHashSet<>();
        boolean fragranceFree = false;
        if (profile != null) {
            allergyTerms.addAll(profile.getFoodAllergies());
            allergyTerms.addAll(profile.getIngredientAllergies());
            allergyTerms.addAll(profile.getSkinSensitivities());
            allergyTerms.addAll(profile.getOtherSensitivities());
            avoidTerms.addAll(profile.getAvoidIngredients());
            if (Boolean.TRUE.equals(profile.getOrganic())) {
                wantedLabels.add("organic");
            }
            if (Boolean.TRUE.equals(profile.getCrueltyFree())) {
                wantedLabels.add("cruelty free");
            }
            for (String preference : profile.getDietaryPreferences()) {
                String lower = preference.toLowerCase(Locale.ROOT);
                if (lower.contains("vegan")) {
                    wantedLabels.add("vegan");
                } else if (lower.contains("vegetarian")) {
                    wantedLabels.add("vegetarian");
                }
            }
            fragranceFree = Boolean.TRUE.equals(profile.getFragranceFree()) && !request.category().isIngested();
        }

        List<String> flagged = flaggedIngredients(request.analysis());
        List<String> criteria = new ArrayList<>();
        if (!flagged.isEmpty()) {
            criteria.add("Does not list ingredients flagged in the scanned product: " + String.join(", ", flagged));
        }
        if (!allergyTerms.isEmpty() || !avoidTerms.isEmpty()) {
            criteria.add("No match for your reported allergies, sensitivities or avoided ingredients in its listed ingredients");
        }
        wantedLabels.forEach(label -> criteria.add("Database label: " + label));
        if (fragranceFree) {
            criteria.add("No fragrance or parfum in its listed ingredients");
        }
        if (flagged.isEmpty() && wantedLabels.isEmpty() && !fragranceFree) {
            return result("none_found", "The scanned product had no flagged ingredients and your profile has no "
                    + "label preferences, so there is no clear basis for recommending a \u201cbetter match\u201d.",
                    source, query, criteria, List.of());
        }

        List<VerifiedProduct> candidates = new ArrayList<>();
        ApiException lastFailure = null;
        int successfulSearches = 0;
        for (String variant : queries) {
            try {
                List<VerifiedProduct> found = database.search(variant, request.category(), CANDIDATES);
                successfulSearches++;
                candidates.addAll(found);
                long usable = candidates.stream().filter(c -> !TextUtils.isBlank(c.ingredientsText())).count();
                if (usable >= 25) {
                    break;
                }
            } catch (ApiException e) {
                lastFailure = e;
            }
        }
        if (successfulSearches == 0 && lastFailure != null) {
            return result("unavailable", lastFailure.getMessage(), source, query, criteria, List.of());
        }
        query = String.join(" / ", queries);

        String originalName = TextUtils.normalize(request.originalName());
        List<String> originalEntries = TextUtils.splitIngredients(request.originalIngredients());
        List<Scored> scored = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (VerifiedProduct candidate : candidates) {
            if (TextUtils.isBlank(candidate.ingredientsText()) || candidate.ingredientsText().length() < 10) {
                continue;
            }
            if (candidate.code().equals(request.originalBarcode())
                    || (!originalName.isEmpty() && TextUtils.normalize(candidate.name()).equals(originalName))) {
                continue;
            }
            if (!seen.add(TextUtils.normalize(candidate.name() + " " + candidate.brand()))) {
                continue;
            }
            if (!isSameProductType(candidate, queries)) {
                continue;
            }
            if (!allergenMatcher.findMatches(allergyTerms, candidate.ingredientsText()).isEmpty()
                    || !allergenMatcher.findMatches(avoidTerms, candidate.ingredientsText()).isEmpty()
                    || allergensTagged(candidate, allergyTerms)) {
                continue;
            }
            boolean hasFragrance = !allergenMatcher.findMatches(List.of("fragrance"), candidate.ingredientsText()).isEmpty();
            if (fragranceFree && hasFragrance) {
                continue;
            }

            EvidenceMatcher candidateText = new EvidenceMatcher(candidate.ingredientsText());
            List<String> avoided = flagged.stream().filter(name -> !candidateText.contains(name)).toList();
            List<String> labelMatches = wantedLabels.stream()
                    .filter(label -> candidate.labels().stream().anyMatch(l -> labelMatches(l, label)))
                    .toList();

            List<String> reasons = new ArrayList<>();
            if (!avoided.isEmpty()) {
                reasons.add("Does not list " + String.join(", ", avoided)
                        + ", which " + (avoided.size() == 1 ? "was" : "were") + " flagged in the scanned product.");
            }
            for (String label : labelMatches) {
                reasons.add("Labelled \u201c" + label + "\u201d in " + candidate.sourceName()
                        + " (a community-reported label, not independently verified by Label Lens).");
            }
            if (fragranceFree) {
                reasons.add("No fragrance, parfum or listed fragrance component in its ingredient list.");
            }
            if (avoided.isEmpty() && labelMatches.isEmpty() && !fragranceFree) {
                continue;
            }
            if (!allergyTerms.isEmpty() || !avoidTerms.isEmpty()) {
                reasons.add("No ingredient matching your reported allergies or avoided ingredients was found in "
                        + "its listed ingredients.");
            }

            List<String> differences = new ArrayList<>();
            EvidenceMatcher originalText = new EvidenceMatcher(request.originalIngredients());
            List<String> onlyInOriginal = originalEntries.stream().filter(e -> !candidateText.contains(e)).limit(6).toList();
            List<String> candidateEntries = TextUtils.splitIngredients(candidate.ingredientsText());
            List<String> onlyInCandidate = candidateEntries.stream().filter(e -> !originalText.contains(e)).limit(6).toList();
            if (!onlyInOriginal.isEmpty()) {
                differences.add("In the scanned product but not listed here: " + String.join(", ", onlyInOriginal));
            }
            if (!onlyInCandidate.isEmpty()) {
                differences.add("Listed here but not in the scanned product: " + String.join(", ", onlyInCandidate));
            }
            differences.add("Ingredient count: " + candidateEntries.size() + " here vs " + originalEntries.size()
                    + " in the scanned product (fewer ingredients does not by itself mean safer).");

            List<String> cautions = new ArrayList<>();
            cautions.add("Ingredient and label data come from " + candidate.sourceName()
                    + ", a community-maintained database, and may be outdated. Check the physical label before buying.");
            if (hasFragrance && !request.category().isIngested()) {
                cautions.add("Contains fragrance or a listed fragrance component.");
            }

            int score = avoided.size() * 3 + labelMatches.size() * 2 + (fragranceFree ? 2 : 0);
            scored.add(new Scored(score, new AlternativeProduct(candidate.name(), candidate.brand(), candidate.code(),
                    TextUtils.truncate(candidate.ingredientsText(), 1500), candidate.labels(), candidate.imageUrl(),
                    candidate.sourceName(), candidate.sourceUrl(), reasons, differences, cautions)));
        }

        List<AlternativeProduct> top = scored.stream()
                .sorted(Comparator.comparingInt(Scored::score).reversed())
                .limit(MAX_RESULTS)
                .map(Scored::product)
                .toList();
        if (top.isEmpty()) {
            return result("none_found", "No product in " + source + " matched the search and met your criteria "
                    + "with a verified ingredient list.", source, query, criteria, List.of());
        }
        return result("found", "Found " + top.size() + " product(s) in " + source + " that may better match your "
                + "preferences.", source, query, criteria, top);
    }

    private static final java.util.regex.Pattern ATTRIBUTE_WORDS = java.util.regex.Pattern.compile(
            "(?i)\\b([a-z]+-free|free|organic|vegan|vegetarian|natural|sensitive|cruelty|unscented|hypoallergenic|"
                    + "gentle|clean|non-toxic|eco|friendly|alternative|without|no|low|reduced|sugar-free|healthy)\\b");

    private static final Set<String> GENERIC_QUERY_WORDS = Set.of("food", "foods", "drink", "drinks", "or", "and",
            "product", "products", "item", "cosmetic", "cosmetics", "skincare", "personal", "care", "household",
            "supplement", "other", "beverage", "&");

    /** Query variants: AI search terms without attribute words, product type, and UK/US spellings. */
    static List<String> searchQueries(Request request) {
        AnalysisResult.AlternativeSearch search = request.analysis().alternativeSearch();
        List<String> raw = new ArrayList<>();
        if (search != null && !TextUtils.isBlank(search.searchTerms())) {
            raw.add(search.searchTerms());
        }
        if (!TextUtils.isBlank(request.analysis().productType())) {
            raw.add(request.analysis().productType());
        }
        Set<String> queries = new LinkedHashSet<>();
        for (String value : raw) {
            String cleaned = ATTRIBUTE_WORDS.matcher(value).replaceAll(" ")
                    .replaceAll("[^\\p{L}\\p{N} '&]", " ").replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
            if (cleaned.length() < 3) {
                continue;
            }
            cleaned = TextUtils.truncate(cleaned, 60);
            if (java.util.Arrays.stream(cleaned.split(" ")).allMatch(GENERIC_QUERY_WORDS::contains)) {
                continue;
            }
            queries.add(cleaned);
            String us = cleaned.replace("moisturis", "moisturiz").replace("colour", "color").replace("flavour", "flavor");
            String uk = cleaned.replace("moisturiz", "moisturis").replace("color", "colour").replace("flavor", "flavour");
            queries.add(us);
            queries.add(uk);
        }
        return queries.stream().limit(4).toList();
    }

    /**
     * Keeps only candidates whose name or categories contain the head noun of a search
     * query (e.g. "spread" for "chocolate hazelnut spread"), so unrelated products are not offered.
     */
    static boolean isSameProductType(VerifiedProduct candidate, List<String> queries) {
        String haystack = " " + TextUtils.normalize(candidate.name() + " " + String.join(" ", candidate.categories())) + " ";
        for (String query : queries) {
            String[] words = TextUtils.normalize(query).split(" ");
            String head = words[words.length - 1];
            if (head.length() < 3) {
                continue;
            }
            String stem = head.endsWith("s") && head.length() > 4 ? head.substring(0, head.length() - 1) : head;
            if (haystack.contains(" " + stem)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> flaggedIngredients(AnalysisResult analysis) {
        List<String> raw = new ArrayList<>();
        analysis.harmfulIngredients().forEach(h -> raw.add(h.name()));
        analysis.userSuitability().conflicts().stream()
                .filter(c -> c.ingredient() != null)
                .forEach(c -> raw.addAll(TextUtils.splitIngredients(c.ingredient())));
        analysis.ingredientsOfConcern().stream().limit(3).forEach(c -> raw.add(c.name()));
        Set<String> seen = new LinkedHashSet<>();
        List<String> names = new ArrayList<>();
        for (String name : raw) {
            String clean = name.replaceAll("\\s*\\([^)]*\\d[^)]*\\)", "").strip();
            if (seen.add(TextUtils.normalize(clean)) && names.size() < 8) {
                names.add(clean);
            }
        }
        return names;
    }

    private static boolean allergensTagged(VerifiedProduct candidate, List<String> allergyTerms) {
        for (String allergen : candidate.allergens()) {
            String tag = TextUtils.normalize(allergen);
            for (String term : allergyTerms) {
                String normalized = TextUtils.normalize(term);
                if (!normalized.isEmpty() && (tag.contains(normalized) || normalized.contains(tag))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean labelMatches(String label, String wanted) {
        String normalized = TextUtils.normalize(label);
        return switch (wanted) {
            case "cruelty free" -> normalized.contains("cruelty free") || normalized.contains("not tested on animals")
                    || normalized.contains("leaping bunny");
            case "organic" -> normalized.contains("organic") || normalized.equals("eu organic") || normalized.contains("bio");
            default -> normalized.contains(wanted);
        };
    }

    private static AlternativesResult result(String status, String message, String source, String query,
                                             List<String> criteria, List<AlternativeProduct> products) {
        List<String> disclaimers = List.of(
                "Alternatives are taken from an open product database; Label Lens does not invent products.",
                "Differences are based only on the listed ingredients and labels. They do not prove a product is "
                        + "healthier or safer, and availability and prices are not checked.");
        return new AlternativesResult(status, message, source, query, criteria, products, disclaimers, Instant.now());
    }

    private record Scored(int score, AlternativeProduct product) {
    }
}
