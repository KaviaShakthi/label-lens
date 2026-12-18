package com.labellens.label_lens_backend.scan;

import com.labellens.label_lens_backend.ai.AnalysisResult;
import com.labellens.label_lens_backend.products.AlternativesResult;

import java.time.Instant;
import java.util.List;

public final class ScanDtos {

    private ScanDtos() {
    }

    public record ScanSummary(
            Long id,
            String productName,
            String category,
            String categoryLabel,
            Instant scannedAt,
            String thumbnailData,
            String suitabilityStatus,
            Integer harmfulCount,
            Integer concernCount
    ) {
    }

    /**
     * Verbatim label information (extracted from the photo and checked by the user), kept separate from
     * the AI-generated interpretation in {@link ScanDetail#analysis()}.
     */
    public record LabelInformation(
            String ingredients,
            String nutrition,
            String allergens,
            String warnings,
            String manufacturer,
            String other,
            String source
    ) {
    }

    /** How this result was produced: extraction method and which LLM provider answered. */
    public record Processing(
            String extractionMethod,
            Integer ocrConfidence,
            String llmProvider,
            String llmModel,
            boolean llmFallbackUsed
    ) {
    }

    public record ScanDetail(
            Long id,
            String productName,
            String category,
            String categoryLabel,
            String audience,
            Instant scannedAt,
            String imageData,
            String ingredientsText,
            String otherLabelText,
            String barcode,
            String textSource,
            Integer ocrConfidence,
            List<String> profileFieldsUsed,
            String modelUsed,
            LabelInformation labelInformation,
            Processing processing,
            AnalysisResult analysis,
            AlternativesResult alternatives
    ) {
    }

    public record ScanStats(long totalScans, long notSuitable, long caution, long withFlaggedIngredients) {
    }
}
