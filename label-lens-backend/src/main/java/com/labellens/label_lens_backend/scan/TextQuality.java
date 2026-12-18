package com.labellens.label_lens_backend.scan;

import java.util.Arrays;
import java.util.List;

/**
 * Heuristic check for OCR garbage (random symbols, consonant clusters) so that
 * corrupted text is never analysed without the user explicitly confirming it.
 */
public record TextQuality(int letterCount, double symbolRatio, double nonWordRatio, boolean likelyGarbled) {

    public static TextQuality assess(String text) {
        if (text == null || text.isBlank()) {
            return new TextQuality(0, 0, 0, true);
        }
        int letters = 0;
        int symbols = 0;
        int counted = 0;
        for (char c : text.toCharArray()) {
            if (Character.isWhitespace(c)) {
                continue;
            }
            counted++;
            if (Character.isLetter(c)) {
                letters++;
            } else if (!Character.isDigit(c) && ",.;:()[]%-/'&+*·•\u2019".indexOf(c) < 0) {
                symbols++;
            }
        }
        List<String> words = Arrays.stream(text.split("[^\\p{L}]+"))
                .filter(w -> w.length() >= 3)
                .toList();
        long nonWords = words.stream()
                .filter(w -> !w.toLowerCase().matches(".*[aeiouy\u00e0-\u00ff].*"))
                .count();
        double symbolRatio = counted == 0 ? 1 : (double) symbols / counted;
        double nonWordRatio = words.isEmpty() ? 1 : (double) nonWords / words.size();
        boolean garbled = letters < 3 || symbolRatio > 0.12 || (words.size() >= 4 && nonWordRatio > 0.35);
        return new TextQuality(letters, symbolRatio, nonWordRatio, garbled);
    }
}
