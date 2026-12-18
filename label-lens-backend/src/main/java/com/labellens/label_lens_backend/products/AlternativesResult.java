package com.labellens.label_lens_backend.products;

import java.time.Instant;
import java.util.List;

/**
 * status: found | none_found | unavailable | unsupported_category | disabled
 */
public record AlternativesResult(
        String status,
        String message,
        String sourceName,
        String searchQuery,
        List<String> criteria,
        List<AlternativeProduct> products,
        List<String> disclaimers,
        Instant generatedAt
) {

    public record AlternativeProduct(
            String name,
            String brand,
            String code,
            String ingredientsText,
            List<String> labels,
            String imageUrl,
            String sourceName,
            String sourceUrl,
            List<String> whyBetterMatch,
            List<String> differences,
            List<String> cautions
    ) {
    }
}
