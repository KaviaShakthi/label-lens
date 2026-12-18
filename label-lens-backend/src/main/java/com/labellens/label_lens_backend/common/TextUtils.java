package com.labellens.label_lens_backend.common;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class TextUtils {

    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");

    private TextUtils() {
    }

    public static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, Math.max(0, max - 1)).strip() + "…";
    }

    /** Lower-case, accent-free, alphanumeric words separated by single spaces. */
    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String noAccents = DIACRITICS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD)).replaceAll("");
        return NON_ALNUM.matcher(noAccents.toLowerCase(Locale.ROOT)).replaceAll(" ").strip();
    }

    /** Trims, removes blanks and case-insensitive duplicates, and caps the list size. */
    public static List<String> cleanList(List<String> values, int maxItems, int maxLength) {
        if (values == null) {
            return new ArrayList<>();
        }
        Set<String> seen = new LinkedHashSet<>();
        List<String> result = new ArrayList<>();
        for (String value : values) {
            String cleaned = trimToNull(value);
            if (cleaned == null) {
                continue;
            }
            cleaned = truncate(cleaned, maxLength);
            if (seen.add(cleaned.toLowerCase(Locale.ROOT)) && result.size() < maxItems) {
                result.add(cleaned);
            }
        }
        return result;
    }

    /**
     * Splits an ingredient declaration on top-level commas/semicolons (commas inside
     * parentheses are kept together) and returns the trimmed entries.
     */
    public static List<String> splitIngredients(String text) {
        List<String> result = new ArrayList<>();
        if (text == null) {
            return result;
        }
        String body = text.replaceFirst("(?is)^.*?\\b(ingredients?|ingr[ée]dients?|composition|inci)\\s*[:\\-]", "");
        StringBuilder current = new StringBuilder();
        int depth = 0;
        for (char c : body.toCharArray()) {
            if (c == '(' || c == '[') {
                depth++;
            } else if ((c == ')' || c == ']') && depth > 0) {
                depth--;
            }
            if ((c == ',' || c == ';' || c == '\n') && depth == 0) {
                addIngredient(result, current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        addIngredient(result, current.toString());
        return result;
    }

    private static void addIngredient(List<String> result, String raw) {
        String cleaned = raw.strip().replaceAll("[.\\s]+$", "");
        if (cleaned.length() >= 2 && cleaned.chars().anyMatch(Character::isLetter)) {
            result.add(cleaned);
        }
    }
}
