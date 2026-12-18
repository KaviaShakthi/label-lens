package com.labellens.label_lens_backend.profile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The minimal subset of a profile sent to the AI for one product, plus the
 * lists the backend uses for its own deterministic conflict checks.
 *
 * @param promptData  data placed in the prompt (never contains name, email or account data)
 * @param fieldsUsed  human-readable names of the fields that were shared, shown to the user
 * @param allergyTerms reported allergies checked against the label
 * @param sensitivityTerms reported skin/other sensitivities checked against the label
 * @param avoidTerms   ingredients the user wants to avoid
 * @param fragranceFree whether the user prefers fragrance-free products
 */
public record ProfileContext(
        Map<String, Object> promptData,
        List<String> fieldsUsed,
        List<String> allergyTerms,
        List<String> sensitivityTerms,
        List<String> avoidTerms,
        boolean fragranceFree,
        String region
) {

    public static ProfileContext empty() {
        return new ProfileContext(new LinkedHashMap<>(), new ArrayList<>(), List.of(), List.of(), List.of(), false, null);
    }

    public boolean hasPreferences() {
        return !promptData.isEmpty();
    }
}
