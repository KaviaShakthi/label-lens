package com.labellens.label_lens_backend.ai;

import com.labellens.label_lens_backend.common.TextUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Checks whether a name or quoted phrase returned by the AI is actually present in
 * the user-verified text. Used to drop invented ingredients, claims and packaging evidence.
 */
public final class EvidenceMatcher {

    private static final Set<String> GENERIC = Set.of(
            "oil", "oils", "extract", "acid", "sodium", "potassium", "calcium", "natural", "added", "powder",
            "juice", "seed", "leaf", "root", "flavour", "flavor", "flavouring", "flavoring", "colour", "color",
            "and", "the", "with", "from", "for", "of", "in", "or", "contains", "fruit", "water", "agent");

    private final String haystack;
    private final Set<String> haystackWords;

    public EvidenceMatcher(String... sources) {
        this.haystack = " " + TextUtils.normalize(String.join(" \n ", Arrays.stream(sources)
                .map(s -> s == null ? "" : s).toList())) + " ";
        this.haystackWords = Set.copyOf(Arrays.asList(haystack.strip().split(" ")));
    }

    public boolean isEmpty() {
        return haystack.isBlank();
    }

    /** True when the phrase (or most of its meaningful words) occurs in the source text. */
    public boolean contains(String phrase) {
        String normalized = TextUtils.normalize(phrase);
        if (normalized.isEmpty()) {
            return false;
        }
        if (haystack.contains(" " + normalized + " ")) {
            return true;
        }
        List<String> tokens = Arrays.stream(normalized.split(" "))
                .filter(t -> t.length() >= 2)
                .toList();
        List<String> meaningful = tokens.stream().filter(t -> !GENERIC.contains(t)).toList();
        if (meaningful.isEmpty()) {
            return false;
        }
        long found = meaningful.stream().filter(this::containsWord).count();
        return found >= 1 && found * 2 >= meaningful.size();
    }

    private boolean containsWord(String token) {
        if (haystackWords.contains(token)) {
            return true;
        }
        // Allow simple plural/singular differences and longer compound words (e.g. "paraben" in "methylparaben").
        if (token.length() >= 5) {
            String stem = token.endsWith("s") ? token.substring(0, token.length() - 1) : token;
            return haystack.contains(stem);
        }
        return false;
    }
}
