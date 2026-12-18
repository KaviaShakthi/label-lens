package com.labellens.label_lens_backend.extraction;

/**
 * Label information split into sections. Every value is verbatim text from the label
 * (OCR or vision transcription); nothing is generated or completed.
 */
public record LabelFields(
        String productName,
        String ingredients,
        String nutrition,
        String allergens,
        String warnings,
        String manufacturer,
        String other
) {

    public static LabelFields empty() {
        return new LabelFields(null, null, null, null, null, null, null);
    }

    public boolean hasAnyText() {
        return notBlank(ingredients) || notBlank(nutrition) || notBlank(allergens) || notBlank(warnings)
                || notBlank(manufacturer) || notBlank(other);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
