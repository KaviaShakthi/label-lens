package com.labellens.label_lens_backend.ai;

import com.labellens.label_lens_backend.common.TextUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Deterministic text matching between profile items (allergies, sensitivities,
 * avoided ingredients) and an ingredient list. It uses a small synonym table for
 * common allergens so that, for example, "tree nuts" matches "Prunus Amygdalus
 * Dulcis Oil". It is a safety net for the AI, not an exhaustive allergen database.
 */
@Component
public class AllergenMatcher {

    public record Match(String profileItem, String matchedTerm, String ingredient, boolean traceOnly) {
    }

    private static final Map<String, List<String>> SYNONYMS = new LinkedHashMap<>();

    static {
        SYNONYMS.put("milk", List.of("milk", "dairy", "whey", "casein", "caseinate", "lactose", "butter", "buttermilk",
                "cream", "cheese", "yogurt", "yoghurt", "ghee", "lactalbumin", "lactoglobulin", "curd", "lactis"));
        SYNONYMS.put("egg", List.of("egg", "eggs", "albumin", "albumen", "ovalbumin", "lysozyme", "ovomucoid", "mayonnaise"));
        SYNONYMS.put("peanut", List.of("peanut", "peanuts", "groundnut", "arachis", "arachis hypogaea"));
        SYNONYMS.put("tree nut", List.of("almond", "almonds", "prunus amygdalus", "prunus dulcis", "hazelnut", "hazelnuts",
                "corylus", "walnut", "walnuts", "juglans", "cashew", "cashews", "anacardium", "pecan", "pistachio",
                "macadamia", "brazil nut", "bertholletia", "pine nut", "praline", "marzipan", "nut", "nuts"));
        SYNONYMS.put("gluten", List.of("gluten", "wheat", "triticum", "barley", "hordeum", "rye", "secale", "malt",
                "spelt", "semolina", "durum", "farro", "kamut", "couscous", "seitan", "bulgur"));
        SYNONYMS.put("wheat", List.of("wheat", "triticum", "semolina", "durum", "spelt", "farina", "couscous", "bulgur"));
        SYNONYMS.put("soy", List.of("soy", "soya", "soybean", "soybeans", "glycine soja", "glycine max", "edamame", "tofu",
                "miso", "tempeh"));
        SYNONYMS.put("fish", List.of("fish", "anchovy", "anchovies", "cod", "salmon", "tuna", "sardine", "haddock",
                "pollock", "fish oil", "fish gelatin"));
        SYNONYMS.put("shellfish", List.of("shellfish", "shrimp", "prawn", "prawns", "crab", "lobster", "crustacean",
                "crustaceans", "krill", "crayfish", "mussel", "mussels", "oyster", "clam", "scallop", "squid"));
        SYNONYMS.put("crustacean", List.of("crustacean", "crustaceans", "shrimp", "prawn", "crab", "lobster", "krill", "crayfish"));
        SYNONYMS.put("sesame", List.of("sesame", "sesamum", "tahini", "benne"));
        SYNONYMS.put("mustard", List.of("mustard", "sinapis"));
        SYNONYMS.put("celery", List.of("celery", "celeriac", "apium graveolens"));
        SYNONYMS.put("lupin", List.of("lupin", "lupine", "lupinus"));
        SYNONYMS.put("sulphite", List.of("sulphite", "sulfite", "sulphites", "sulfites", "sulphur dioxide", "sulfur dioxide",
                "metabisulphite", "metabisulfite", "bisulphite", "bisulfite", "e220", "e221", "e222", "e223", "e224",
                "e226", "e227", "e228"));
        SYNONYMS.put("fragrance", List.of("fragrance", "parfum", "perfume", "limonene", "linalool", "citral", "geraniol",
                "eugenol", "isoeugenol", "coumarin", "citronellol", "cinnamal", "hexyl cinnamal", "amyl cinnamal",
                "benzyl salicylate", "benzyl benzoate", "benzyl cinnamate", "farnesol", "alpha isomethyl ionone",
                "hydroxycitronellal", "anise alcohol", "evernia prunastri", "oakmoss"));
        SYNONYMS.put("paraben", List.of("paraben", "parabens", "methylparaben", "ethylparaben", "propylparaben",
                "butylparaben", "isobutylparaben"));
        SYNONYMS.put("sulfate", List.of("sodium lauryl sulfate", "sodium laureth sulfate", "ammonium lauryl sulfate",
                "sodium lauryl sulphate", "sodium laureth sulphate", "sls", "sles"));
        SYNONYMS.put("lanolin", List.of("lanolin", "wool wax", "wool fat", "adeps lanae"));
        SYNONYMS.put("latex", List.of("latex", "natural rubber"));
        SYNONYMS.put("nickel", List.of("nickel"));
        SYNONYMS.put("gelatin", List.of("gelatin", "gelatine"));
        SYNONYMS.put("corn", List.of("corn", "maize", "zea mays", "cornstarch", "corn starch"));
        SYNONYMS.put("coconut", List.of("coconut", "cocos nucifera"));
        SYNONYMS.put("added sugar", List.of("sugar", "glucose syrup", "fructose", "dextrose", "sucrose", "corn syrup",
                "invert sugar", "maltodextrin", "honey", "agave"));
    }

    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("dairy", "milk"), Map.entry("lactose", "milk"), Map.entry("cow s milk", "milk"),
            Map.entry("eggs", "egg"), Map.entry("peanuts", "peanut"), Map.entry("groundnut", "peanut"),
            Map.entry("tree nuts", "tree nut"), Map.entry("nuts", "tree nut"), Map.entry("nut", "tree nut"),
            Map.entry("soya", "soy"), Map.entry("soybean", "soy"), Map.entry("soybeans", "soy"),
            Map.entry("shellfish", "shellfish"), Map.entry("crustaceans", "crustacean"),
            Map.entry("sulphites", "sulphite"), Map.entry("sulfites", "sulphite"), Map.entry("sulfite", "sulphite"),
            Map.entry("fragrances", "fragrance"), Map.entry("perfume", "fragrance"), Map.entry("parfum", "fragrance"),
            Map.entry("parabens", "paraben"), Map.entry("sulfates", "sulfate"), Map.entry("sulphates", "sulfate"),
            Map.entry("sulphate", "sulfate"), Map.entry("sls", "sulfate"), Map.entry("gelatine", "gelatin"),
            Map.entry("maize", "corn"), Map.entry("sugar", "added sugar"), Map.entry("lupine", "lupin"));

    /** Words that make a dairy/nut term refer to something else (e.g. "shea butter", "coconut milk"). */
    private static final Pattern NON_DAIRY_CONTEXT = Pattern.compile(
            "\\b(shea|cocoa|cacao|mango|kokum|coconut|almond|oat|soy|soya|rice|cashew|peanut|nut|illipe|murumuru|"
                    + "cupuacu|avocado|apple|thistle|weed|cleansing|body|hair)\\b");

    public List<Match> findMatches(List<String> profileItems, String ingredientsText) {
        List<Match> matches = new ArrayList<>();
        if (profileItems == null || profileItems.isEmpty() || TextUtils.isBlank(ingredientsText)) {
            return matches;
        }
        List<String> entries = TextUtils.splitIngredients(ingredientsText);
        boolean afterMayContain = false;
        List<Boolean> traceFlags = new ArrayList<>();
        for (String entry : entries) {
            String lower = entry.toLowerCase();
            if (lower.contains("may contain") || lower.contains("traces") || lower.contains("may also contain")) {
                afterMayContain = true;
            }
            traceFlags.add(afterMayContain);
        }

        Set<String> seen = new LinkedHashSet<>();
        for (String profileItem : profileItems) {
            for (String term : expand(profileItem)) {
                Pattern wordPattern = Pattern.compile("(^| )" + Pattern.quote(term) + "( |$)");
                for (int i = 0; i < entries.size(); i++) {
                    // "wheat, barley and nuts": report "nuts", not the whole phrase.
                    for (String part : splitConjunctions(entries.get(i))) {
                        String normalizedPart = TextUtils.normalize(part);
                        if (!wordPattern.matcher(normalizedPart).find() || isFalsePositive(term, normalizedPart)) {
                            continue;
                        }
                        String ingredient = withoutTracePrefix(part);
                        String key = profileItem.toLowerCase() + "|" + TextUtils.normalize(ingredient);
                        if (seen.add(key)) {
                            matches.add(new Match(profileItem, term, ingredient, traceFlags.get(i)));
                        }
                    }
                }
            }
        }
        return matches;
    }

    private static final Pattern CONJUNCTION = Pattern.compile("(?i)\\s+and\\s+|\\s*&\\s*");
    private static final Pattern TRACE_PREFIX = Pattern.compile(
            "(?i)^(?:(?:may|can)\\s+(?:also\\s+)?contain\\s*(?::\\s*)?(?:(?:traces?|small\\s+amounts?)\\s+of\\s+)?"
                    + "|contains?\\s*:\\s*|traces?\\s+of\\s+)");

    /**
     * Splits "barley and nuts" into its parts; no synonym contains "and", so no match is lost. Entries with
     * brackets ("Mono- and diglycerides (E471)") are left whole so that a part is never a broken fragment.
     */
    static List<String> splitConjunctions(String entry) {
        if (entry.indexOf('(') >= 0 || entry.indexOf(')') >= 0) {
            return List.of(entry);
        }
        List<String> parts = new ArrayList<>();
        for (String part : CONJUNCTION.split(entry)) {
            if (!part.isBlank()) {
                parts.add(part.strip());
            }
        }
        return parts.isEmpty() ? List.of(entry) : parts;
    }

    /** "May contain traces of peanuts" -> "peanuts" (the trace flag already records the context). */
    static String withoutTracePrefix(String part) {
        String stripped = TRACE_PREFIX.matcher(part.strip()).replaceFirst("").strip();
        stripped = stripped.replaceAll("[.;:]+$", "").strip();
        return stripped.isEmpty() ? part.strip() : stripped;
    }

    static List<String> expand(String profileItem) {
        String normalized = TextUtils.normalize(profileItem)
                .replaceAll("\\b(allergy|allergic|intolerance|intolerant|sensitivity|sensitive|free)\\b", "")
                .replaceAll("\\s+", " ").strip();
        Set<String> terms = new LinkedHashSet<>();
        if (normalized.isEmpty()) {
            return List.of();
        }
        terms.add(normalized);
        String key = ALIASES.getOrDefault(normalized, normalized);
        if (!SYNONYMS.containsKey(key) && normalized.endsWith("s")) {
            String singular = normalized.substring(0, normalized.length() - 1);
            key = ALIASES.getOrDefault(singular, singular);
            terms.add(singular);
        }
        List<String> synonyms = SYNONYMS.get(key);
        if (synonyms != null) {
            synonyms.forEach(s -> terms.add(TextUtils.normalize(s)));
        }
        return List.copyOf(terms);
    }

    private static boolean isFalsePositive(String term, String normalizedEntry) {
        if (Set.of("milk", "butter", "cream", "dairy").contains(term)) {
            return NON_DAIRY_CONTEXT.matcher(normalizedEntry).find();
        }
        return false;
    }
}
