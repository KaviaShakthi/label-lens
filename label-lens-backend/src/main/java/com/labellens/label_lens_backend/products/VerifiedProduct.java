package com.labellens.label_lens_backend.products;

import java.util.List;

/** A product record taken verbatim from a public product database. Nothing here is AI-generated. */
public record VerifiedProduct(
        String code,
        String name,
        String brand,
        String ingredientsText,
        List<String> labels,
        List<String> allergens,
        List<String> categories,
        List<PackagingPart> packaging,
        String imageUrl,
        String sourceName,
        String sourceUrl
) {

    public record PackagingPart(String material, String shape, String recycling) {
    }

    /** Compact text used as evidence in prompts and grounding checks. */
    public String evidenceText() {
        StringBuilder builder = new StringBuilder();
        if (name != null) {
            builder.append(name).append(". ");
        }
        if (brand != null) {
            builder.append(brand).append(". ");
        }
        if (!labels.isEmpty()) {
            builder.append("Labels: ").append(String.join(", ", labels)).append(". ");
        }
        for (PackagingPart part : packaging) {
            builder.append("Packaging: ").append(part.shape() == null ? "" : part.shape() + " ")
                    .append(part.material() == null ? "" : part.material())
                    .append(part.recycling() == null ? "" : " (" + part.recycling() + ")").append(". ");
        }
        return builder.toString();
    }
}
