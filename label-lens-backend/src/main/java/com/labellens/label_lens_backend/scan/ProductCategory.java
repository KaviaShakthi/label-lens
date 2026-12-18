package com.labellens.label_lens_backend.scan;

import com.labellens.label_lens_backend.common.ApiException;

import java.util.Locale;

public enum ProductCategory {
    FOOD("food", "Food or drink"),
    SUPPLEMENT("supplement", "Dietary supplement"),
    COSMETIC("cosmetic", "Cosmetic or skincare"),
    PERSONAL_CARE("personal_care", "Personal care"),
    HOUSEHOLD("household", "Household product"),
    OTHER("other", "Other");

    private final String value;
    private final String label;

    ProductCategory(String value, String label) {
        this.value = value;
        this.label = label;
    }

    public String value() {
        return value;
    }

    public String label() {
        return label;
    }

    public boolean isIngested() {
        return this == FOOD || this == SUPPLEMENT;
    }

    public boolean isTopical() {
        return this == COSMETIC || this == PERSONAL_CARE || this == HOUSEHOLD;
    }

    public static ProductCategory from(String raw) {
        if (raw == null || raw.isBlank()) {
            return OTHER;
        }
        String normalized = raw.strip().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        for (ProductCategory category : values()) {
            if (category.value.equals(normalized)) {
                return category;
            }
        }
        throw ApiException.badRequest("INVALID_CATEGORY",
                "Category must be one of: food, supplement, cosmetic, personal_care, household, other.");
    }
}
