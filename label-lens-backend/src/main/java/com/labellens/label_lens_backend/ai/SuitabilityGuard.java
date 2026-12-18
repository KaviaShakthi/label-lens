package com.labellens.label_lens_backend.ai;

import com.labellens.label_lens_backend.ai.AnalysisResult.HarmfulIngredient;
import com.labellens.label_lens_backend.ai.AnalysisResult.SuitabilityConflict;
import com.labellens.label_lens_backend.ai.AnalysisResult.UserSuitability;
import com.labellens.label_lens_backend.common.TextUtils;
import com.labellens.label_lens_backend.profile.ProfileContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Applies deterministic checks on top of the AI's personal-suitability verdict:
 * a reported allergen or avoided ingredient that literally appears in the
 * verified ingredient list can never be reported as "suitable".
 */
@Component
public class SuitabilityGuard {

    private final AllergenMatcher matcher;

    public SuitabilityGuard(AllergenMatcher matcher) {
        this.matcher = matcher;
    }

    public AnalysisResult apply(AnalysisResult result, ProfileContext profile, String ingredientsText) {
        UserSuitability ai = result.userSuitability();
        List<SuitabilityConflict> conflicts = new ArrayList<>(ai.conflicts());
        Set<String> allergensPresent = new LinkedHashSet<>(ai.allergensPresent());
        List<String> adjustments = new ArrayList<>(ai.adjustments());
        String status = ai.status();
        String headline = ai.headline();

        if (!profile.hasPreferences()) {
            return replace(result, new UserSuitability("insufficient_information",
                    "No profile preferences to compare",
                    "Add allergies, sensitivities and preferences to your profile to get a personalised check. "
                            + ai.summary(),
                    ai.matches(), conflicts, ai.allergensPresent(), ai.concerns(), ai.missingInformation(),
                    false, adjustments), result.harmfulIngredients());
        }

        List<AllergenMatcher.Match> allergyMatches = matcher.findMatches(profile.allergyTerms(), ingredientsText);
        List<AllergenMatcher.Match> sensitivityMatches = matcher.findMatches(profile.sensitivityTerms(), ingredientsText);
        List<AllergenMatcher.Match> avoidMatches = matcher.findMatches(profile.avoidTerms(), ingredientsText);
        List<AllergenMatcher.Match> fragranceMatches = profile.fragranceFree()
                ? matcher.findMatches(List.of("fragrance"), ingredientsText) : List.of();

        boolean hardConflict = false;
        boolean traceConflict = false;
        boolean allergyConflict = false;
        for (AllergenMatcher.Match match : allergyMatches) {
            if (allergensPresent.stream().noneMatch(existing -> sameIngredient(existing, match.ingredient()))) {
                allergensPresent.add(match.traceOnly() ? match.ingredient() + " (may contain)" : match.ingredient());
            }
            addConflict(conflicts, match, "allergy", match.traceOnly()
                    ? "The label lists \u201c" + match.ingredient() + "\u201d as a possible trace, which relates to \u201c"
                    + match.profileItem() + "\u201d in your reported allergies."
                    : "The ingredient list includes \u201c" + match.ingredient() + "\u201d, which matches \u201c"
                    + match.profileItem() + "\u201d in your reported allergies.");
            if (match.traceOnly()) {
                traceConflict = true;
            } else {
                hardConflict = true;
                allergyConflict = true;
            }
        }
        for (AllergenMatcher.Match match : sensitivityMatches) {
            addConflict(conflicts, match, "sensitivity", "The ingredient list includes \u201c" + match.ingredient()
                    + "\u201d, which matches \u201c" + match.profileItem() + "\u201d in your reported sensitivities.");
            if (match.traceOnly()) {
                traceConflict = true;
            } else {
                hardConflict = true;
                allergyConflict = true;
            }
        }
        for (AllergenMatcher.Match match : avoidMatches) {
            addConflict(conflicts, match, "avoid_list", "The ingredient list includes \u201c" + match.ingredient()
                    + "\u201d, which matches \u201c" + match.profileItem() + "\u201d on your list of ingredients to avoid.");
            if (match.traceOnly()) {
                traceConflict = true;
            } else {
                hardConflict = true;
            }
        }
        for (AllergenMatcher.Match match : fragranceMatches) {
            addConflict(conflicts, match, "preference", "You prefer fragrance-free products, and the ingredient list includes \u201c"
                    + match.ingredient() + "\u201d (fragrance or a listed fragrance component).");
            hardConflict = hardConflict || !match.traceOnly();
        }

        if (hardConflict && !"not_suitable".equals(status)) {
            adjustments.add("Label Lens changed the result from \u201c" + readable(status)
                    + "\u201d to \u201cnot suitable\u201d because an item from your profile appears in the ingredient list.");
            status = "not_suitable";
            headline = allergyConflict
                    ? "Not suitable based on a reported allergy or sensitivity"
                    : "Not suitable based on your preferences";
        } else if (traceConflict && "suitable".equals(status)) {
            adjustments.add("Label Lens changed the result from \u201csuitable\u201d to \u201ccaution\u201d because of a "
                    + "\u201cmay contain\u201d statement that relates to your profile.");
            status = "caution";
            headline = "Caution: possible traces of something in your profile";
        }

        List<HarmfulIngredient> harmful = result.harmfulIngredients().stream().map(h -> {
            boolean matched = java.util.stream.Stream.concat(allergyMatches.stream(), sensitivityMatches.stream())
                    .anyMatch(m -> sameIngredient(m.ingredient(), h.name()));
            if (!matched || h.allergyConflict()) {
                return h;
            }
            return new HarmfulIngredient(h.name(), h.plainExplanation(), h.reason(), h.concerns(), h.exposureNotes(),
                    h.evidenceLevel(), true, "Matches an allergy or sensitivity in your profile.", h.evidence());
        }).toList();

        UserSuitability updated = new UserSuitability(status, headline, ai.summary(), ai.matches(), conflicts,
                List.copyOf(allergensPresent), ai.concerns(), ai.missingInformation(), true, adjustments);
        return replace(result, updated, harmful);
    }

    private static void addConflict(List<SuitabilityConflict> conflicts, AllergenMatcher.Match match, String type,
                                    String explanation) {
        boolean alreadyListed = conflicts.stream()
                .anyMatch(c -> c.ingredient() != null && sameIngredient(c.ingredient(), match.ingredient()));
        if (!alreadyListed) {
            conflicts.add(new SuitabilityConflict(match.ingredient(), match.profileItem(), type, explanation,
                    "label_lens_check"));
        }
    }

    private static boolean sameIngredient(String a, String b) {
        String x = TextUtils.normalize(a);
        String y = TextUtils.normalize(b);
        return !x.isEmpty() && !y.isEmpty() && (x.contains(y) || y.contains(x));
    }

    private static String readable(String status) {
        return status.replace('_', ' ');
    }

    private static AnalysisResult replace(AnalysisResult r, UserSuitability suitability, List<HarmfulIngredient> harmful) {
        return new AnalysisResult(r.schemaVersion(), r.productName(), r.productType(), r.overallSummary(), harmful,
                r.goodIngredients(), r.ingredientsOfConcern(), r.greenwashingAnalysis(), suitability,
                r.alternativeSearch(), r.packagingDisposal(), r.limitations(), r.confidenceAndEvidence());
    }
}
