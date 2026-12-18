package com.labellens.label_lens_backend.scan;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Body of POST /api/analyze: user-verified label text plus references to the uploads it came from.
 * No images are accepted here: images are processed by the extraction stage (OCR first).
 */
public record AnalyzeRequest(
        @Size(max = 150, message = "Product name must be 150 characters or fewer.")
        String productName,

        @NotBlank(message = "Choose a product category.")
        String category,

        @Size(max = 20)
        String audience,

        @NotBlank(message = "Ingredient text is required. Scan the label or type the ingredients.")
        @Size(max = 8000, message = "Ingredient text must be 8000 characters or fewer.")
        String ingredientsText,

        @Size(max = 6000, message = "Other label text must be 6000 characters or fewer.")
        String otherLabelText,

        @Size(max = 4000, message = "Nutrition text must be 4000 characters or fewer.")
        String nutritionText,

        @Size(max = 2000, message = "Allergen text must be 2000 characters or fewer.")
        String allergenText,

        @Size(max = 3000, message = "Warnings must be 3000 characters or fewer.")
        String warningsText,

        @Size(max = 2000, message = "Manufacturer text must be 2000 characters or fewer.")
        String manufacturerText,

        @Pattern(regexp = "^$|^[0-9]{8,14}$", message = "Barcode must be 8-14 digits.")
        String barcode,

        @Size(max = 2, message = "At most 2 uploads can be referenced.")
        List<@Pattern(regexp = "^[0-9a-fA-F-]{36}$", message = "Invalid upload reference.") String> extractionIds,

        /** Only "manual" or "database" are accepted from clients; ocr/vision are derived from the uploads. */
        @Size(max = 20)
        String textSource,

        Boolean textQualityAcknowledged
) {

    public boolean qualityAcknowledged() {
        return Boolean.TRUE.equals(textQualityAcknowledged);
    }

    public List<String> extractionIdsOrEmpty() {
        return extractionIds == null ? List.of() : extractionIds;
    }
}
