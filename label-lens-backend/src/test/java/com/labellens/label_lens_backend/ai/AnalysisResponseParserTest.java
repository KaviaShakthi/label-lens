package com.labellens.label_lens_backend.ai;

import com.labellens.label_lens_backend.support.Fixtures;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalysisResponseParserTest {

    private final AnalysisResponseParser parser = new AnalysisResponseParser(JsonMapper.builder().build());
    private final AnalysisResponseParser.Evidence evidence = new AnalysisResponseParser.Evidence(
            Fixtures.INGREDIENTS, Fixtures.OTHER_TEXT, null, false, null, true);

    @Test
    void parsesValidAnalysisAndNormalisesEnums() {
        AnalysisResult result = parser.parse(Fixtures.ANALYSIS, evidence, "m");
        assertThat(result.overallSummary()).contains("moisturising");
        assertThat(result.harmfulIngredients()).extracting(AnalysisResult.HarmfulIngredient::name)
                .containsExactly("Methylparaben");
        assertThat(result.harmfulIngredients().get(0).evidenceLevel()).isEqualTo("limited");
        assertThat(result.greenwashingAnalysis()).hasSize(1);
        assertThat(result.greenwashingAnalysis().get(0).assessment()).isEqualTo("potentially_misleading");
        assertThat(result.ingredientsOfConcern().get(0).dependsOn()).containsExactly("individual_sensitivity");
        assertThat(result.confidenceAndEvidence().ingredientCount()).isEqualTo(9);
    }

    @Test
    void removesItemsThatAreNotInTheEvidence() {
        AnalysisResult result = parser.parse(Fixtures.ANALYSIS, evidence, "m");
        // Triclosan (ingredient), "Vegan certified" (claim), aluminium pump (packaging) are not on the label.
        assertThat(result.confidenceAndEvidence().removedUnverifiedItems()).isEqualTo(3);
        assertThat(result.packagingDisposal().components()).extracting(AnalysisResult.PackagingComponent::material)
                .containsExactly("PET plastic");
        assertThat(result.limitations()).anyMatch(l -> l.contains("could not be matched"));
    }

    @Test
    void acceptsCodeFencesAndReasoningBlocks() {
        String wrapped = "<think>let me think</think>```json\n" + Fixtures.ANALYSIS + "\n```";
        assertThat(parser.parse(wrapped, evidence, "m").harmfulIngredients()).hasSize(1);
    }

    @Test
    void fillsMissingSectionsWithSafeDefaults() {
        AnalysisResult result = parser.parse("{\"overallSummary\": \"Short.\"}", evidence, "m");
        assertThat(result.harmfulIngredients()).isEmpty();
        assertThat(result.userSuitability().status()).isEqualTo("insufficient_information");
        assertThat(result.packagingDisposal().identified()).isFalse();
        assertThat(result.packagingDisposal().moreInfoNeeded()).isNotEmpty();
        assertThat(result.confidenceAndEvidence().missingFields())
                .contains("harmfulIngredients", "userSuitability", "packagingDisposal");
        assertThat(result.confidenceAndEvidence().overallConfidence()).isEqualTo("low");
    }

    @Test
    void rejectsEmptyMalformedTruncatedAndIrrelevantOutput() {
        assertThatThrownBy(() -> parser.parse("", evidence, "m")).isInstanceOf(MalformedAiResponseException.class);
        assertThatThrownBy(() -> parser.parse("Sorry, I cannot help.", evidence, "m"))
                .isInstanceOf(MalformedAiResponseException.class);
        assertThatThrownBy(() -> parser.parse(Fixtures.ANALYSIS.substring(0, 400), evidence, "m"))
                .isInstanceOf(MalformedAiResponseException.class);
        assertThatThrownBy(() -> parser.parse("{\"foo\": 1}", evidence, "m"))
                .isInstanceOf(MalformedAiResponseException.class);
    }

    @Test
    void coercesWrongTypes() {
        String json = "{\"overallSummary\": [\"a\", \"b\"], \"harmfulIngredients\": {\"name\": \"Methylparaben\", "
                + "\"reason\": 5}, \"limitations\": \"single string\"}";
        AnalysisResult result = parser.parse(json, evidence, "m");
        assertThat(result.overallSummary()).isEqualTo("a; b");
        assertThat(result.harmfulIngredients()).hasSize(1);
        assertThat(result.harmfulIngredients().get(0).reason()).isEqualTo("5");
        assertThat(result.limitations()).contains("single string");
    }

    @Test
    void replacesLeakedFieldNamesWithPlainWords() {
        assertThat(AnalysisResponseParser.humanize("Matches your 'skinSensitivities' and prefersFragranceFree"))
                .isEqualTo("Matches your skin sensitivities and fragrance-free preference");
    }
}
