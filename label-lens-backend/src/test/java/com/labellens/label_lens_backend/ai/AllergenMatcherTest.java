package com.labellens.label_lens_backend.ai;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AllergenMatcherTest {

    private final AllergenMatcher matcher = new AllergenMatcher();

    @Test
    void matchesSynonymsAndLatinNames() {
        List<AllergenMatcher.Match> matches = matcher.findMatches(List.of("Tree nuts"),
                "Aqua, Glycerin, Prunus Amygdalus Dulcis Oil, Tocopherol");
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).ingredient()).isEqualTo("Prunus Amygdalus Dulcis Oil");
    }

    @Test
    void doesNotTreatSheaOrCocoaButterAsDairy() {
        assertThat(matcher.findMatches(List.of("milk"), "Shea Butter, Cocoa Butter, Coconut Milk")).isEmpty();
        assertThat(matcher.findMatches(List.of("dairy"), "Sugar, Butter (Milk), Whey Powder")).hasSize(2);
    }

    @Test
    void flagsMayContainAsTraceOnly() {
        List<AllergenMatcher.Match> matches = matcher.findMatches(List.of("peanuts"),
                "Oats, Sugar, Salt. May contain peanuts");
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).traceOnly()).isTrue();
    }

    @Test
    void matchesFragranceComponentsAndParabens() {
        assertThat(matcher.findMatches(List.of("fragrance"), "Aqua, Parfum, Linalool")).hasSize(2);
        assertThat(matcher.findMatches(List.of("parabens"), "Aqua, Methylparaben, Propylparaben")).hasSize(2);
    }

    @Test
    void wholeWordMatchingAvoidsSubstringFalsePositives() {
        assertThat(matcher.findMatches(List.of("egg"), "Eggplant powder")).isEmpty();
        assertThat(matcher.findMatches(List.of("nuts"), "Nutmeg, Coconut")).isEmpty();
    }

    @Test
    void reportsTheMatchingPartOfCombinedStatements() {
        List<AllergenMatcher.Match> nuts = matcher.findMatches(List.of("Tree nuts"),
                "Whole grain rolled oats (100%). May contain traces of wheat, barley and nuts.");
        assertThat(nuts).extracting(AllergenMatcher.Match::ingredient).containsExactly("nuts");
        assertThat(nuts.get(0).traceOnly()).isTrue();

        // Previously the whole phrase was skipped because "cocoa" made "milk" look non-dairy.
        assertThat(matcher.findMatches(List.of("milk"), "Sugar, cocoa butter and milk powder"))
                .extracting(AllergenMatcher.Match::ingredient).containsExactly("milk powder");

        // Bracketed entries are never split into fragments.
        assertThat(matcher.findMatches(List.of("soy"), "Emulsifier (mono- and diglycerides, soy lecithin)"))
                .hasSize(1);
        assertThat(AllergenMatcher.withoutTracePrefix("May contain traces of peanuts.")).isEqualTo("peanuts");
        assertThat(AllergenMatcher.withoutTracePrefix("Contains: Milk")).isEqualTo("Milk");
    }
}
