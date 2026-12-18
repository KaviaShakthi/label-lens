package com.labellens.label_lens_backend.ai;

import java.util.List;

/**
 * Validated, normalised analysis returned to the frontend. Every list is
 * non-null and every enum-like field holds one of the documented values.
 */
public record AnalysisResult(
        int schemaVersion,
        String productName,
        String productType,
        String overallSummary,
        List<HarmfulIngredient> harmfulIngredients,
        List<GoodIngredient> goodIngredients,
        List<ConcernIngredient> ingredientsOfConcern,
        List<MarketingClaim> greenwashingAnalysis,
        UserSuitability userSuitability,
        AlternativeSearch alternativeSearch,
        PackagingDisposal packagingDisposal,
        List<String> limitations,
        ConfidenceAndEvidence confidenceAndEvidence
) {

    public static final int SCHEMA_VERSION = 2;

    /** evidenceLevel: established | limited | context_dependent */
    public record HarmfulIngredient(
            String name,
            String plainExplanation,
            String reason,
            String concerns,
            String exposureNotes,
            String evidenceLevel,
            boolean allergyConflict,
            String allergyConflictNote,
            String evidence
    ) {
    }

    public record GoodIngredient(
            String name,
            String plainExplanation,
            String purpose,
            String benefits,
            String whyIncluded,
            String limitations
    ) {
    }

    /** dependsOn values: concentration | exposure | individual_sensitivity | source_or_processing | amount_consumed */
    public record ConcernIngredient(
            String name,
            String plainExplanation,
            String whyContextNeeded,
            String missingInformation,
            List<String> dependsOn
    ) {
    }

    /**
     * source: label_text | image | product_database
     * assessment: supported | partially_supported | unverifiable | potentially_misleading | contradicted
     */
    public record MarketingClaim(
            String claim,
            String source,
            String assessment,
            String explanation,
            String evidenceNeeded
    ) {
    }

    /** status: suitable | caution | not_suitable | insufficient_information */
    public record UserSuitability(
            String status,
            String headline,
            String summary,
            List<String> matches,
            List<SuitabilityConflict> conflicts,
            List<String> allergensPresent,
            List<String> concerns,
            List<String> missingInformation,
            boolean profileProvided,
            List<String> adjustments
    ) {
    }

    /**
     * type: allergy | sensitivity | dietary | preference | health_consideration | avoid_list
     * source: ai | label_lens_check (deterministic text match performed by the backend)
     */
    public record SuitabilityConflict(
            String ingredient,
            String profileItem,
            String type,
            String explanation,
            String source
    ) {
    }

    public record AlternativeSearch(
            String searchTerms,
            String productCategory,
            List<String> desiredAttributes
    ) {
    }

    /** recyclability: technically_recyclable | limited | not_recyclable | unknown */
    public record PackagingComponent(
            String component,
            String material,
            String plasticCode,
            String recyclability,
            String evidence,
            String evidenceSource
    ) {
    }

    public record RecyclingSymbol(String symbol, String meaning) {
    }

    public record PackagingDisposal(
            boolean identified,
            List<PackagingComponent> components,
            List<RecyclingSymbol> recyclingSymbols,
            List<String> steps,
            String technicalRecyclability,
            String localAcceptance,
            String specialDisposal,
            List<String> moreInfoNeeded
    ) {
    }

    /**
     * overallConfidence: high | medium | low
     * ingredientListCompleteness: complete | possibly_incomplete | incomplete | unknown
     */
    public record ConfidenceAndEvidence(
            String overallConfidence,
            String ingredientListCompleteness,
            List<String> basis,
            String notes,
            int ingredientCount,
            int removedUnverifiedItems,
            List<String> missingFields,
            String model
    ) {
    }
}
