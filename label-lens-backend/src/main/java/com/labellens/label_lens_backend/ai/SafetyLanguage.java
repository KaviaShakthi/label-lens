package com.labellens.label_lens_backend.ai;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Removes absolute safety claims from AI-written text: an ingredient list alone can never
 * establish that a product is completely safe.
 */
public final class SafetyLanguage {

    private static final Map<Pattern, String> REPLACEMENTS = new LinkedHashMap<>();

    static {
        REPLACEMENTS.put(Pattern.compile("(?i)\\b(?:completely|totally|perfectly|entirely|absolutely|fully|100%|guaranteed)\\s+safe\\b"),
                "without identified concerns in the available label information");
        REPLACEMENTS.put(Pattern.compile("(?i)\\bsafe for (?:everyone|everybody|all)\\b"),
                "without identified concerns for most people based on the label (individual needs vary)");
        REPLACEMENTS.put(Pattern.compile("(?i)\\b(?:risk[- ]free|zero[- ]risk|harmless)\\b"),
                "low-concern based on the label information");
    }

    private SafetyLanguage() {
    }

    public static String soften(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        String result = value;
        for (Map.Entry<Pattern, String> entry : REPLACEMENTS.entrySet()) {
            result = entry.getKey().matcher(result).replaceAll(entry.getValue());
        }
        return result;
    }
}
