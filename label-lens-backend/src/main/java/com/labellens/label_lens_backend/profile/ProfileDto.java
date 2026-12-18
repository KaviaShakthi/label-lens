package com.labellens.label_lens_backend.profile;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Request/response body for the user's profile. All fields are optional. */
public record ProfileDto(
        @Size(max = 80) String name,
        @Size(max = 40) String ageGroup,
        @Size(max = 80) String region,
        @Size(max = 500) String additionalNotes,
        @Size(max = 200) String currentDietPlan,
        @Size(max = 30, message = "Add at most 30 items.")
        List<@Size(max = 80, message = "Each item must be 80 characters or fewer.") @Pattern(regexp = ITEM_PATTERN, message = "Use letters, numbers, spaces and basic punctuation only.") String> foodAllergies,
        @Size(max = 30, message = "Add at most 30 items.")
        List<@Size(max = 80, message = "Each item must be 80 characters or fewer.") @Pattern(regexp = ITEM_PATTERN, message = "Use letters, numbers, spaces and basic punctuation only.") String> ingredientAllergies,
        @Size(max = 30, message = "Add at most 30 items.")
        List<@Size(max = 80, message = "Each item must be 80 characters or fewer.") @Pattern(regexp = ITEM_PATTERN, message = "Use letters, numbers, spaces and basic punctuation only.") String> skinSensitivities,
        @Size(max = 30, message = "Add at most 30 items.")
        List<@Size(max = 80, message = "Each item must be 80 characters or fewer.") @Pattern(regexp = ITEM_PATTERN, message = "Use letters, numbers, spaces and basic punctuation only.") String> otherSensitivities,
        @Size(max = 30, message = "Add at most 30 items.")
        List<@Size(max = 80, message = "Each item must be 80 characters or fewer.") @Pattern(regexp = ITEM_PATTERN, message = "Use letters, numbers, spaces and basic punctuation only.") String> healthConsiderations,
        @Size(max = 30, message = "Add at most 30 items.")
        List<@Size(max = 80, message = "Each item must be 80 characters or fewer.") @Pattern(regexp = ITEM_PATTERN, message = "Use letters, numbers, spaces and basic punctuation only.") String> dietaryRestrictions,
        @Size(max = 30, message = "Add at most 30 items.")
        List<@Size(max = 80, message = "Each item must be 80 characters or fewer.") @Pattern(regexp = ITEM_PATTERN, message = "Use letters, numbers, spaces and basic punctuation only.") String> dietaryPreferences,
        @Size(max = 30, message = "Add at most 30 items.")
        List<@Size(max = 80, message = "Each item must be 80 characters or fewer.") @Pattern(regexp = ITEM_PATTERN, message = "Use letters, numbers, spaces and basic punctuation only.") String> preferredIngredients,
        @Size(max = 30, message = "Add at most 30 items.")
        List<@Size(max = 80, message = "Each item must be 80 characters or fewer.") @Pattern(regexp = ITEM_PATTERN, message = "Use letters, numbers, spaces and basic punctuation only.") String> avoidIngredients,
        @Size(max = 30, message = "Add at most 30 items.")
        List<@Size(max = 80, message = "Each item must be 80 characters or fewer.") @Pattern(regexp = ITEM_PATTERN, message = "Use letters, numbers, spaces and basic punctuation only.") String> otherPreferences,
        Boolean crueltyFree,
        Boolean organic,
        Boolean fragranceFree,
        Boolean shareHealthWithAi,
        Instant updatedAt
) {

    /** Letters (any language), digits, spaces and basic punctuation used in ingredient names. */
    public static final String ITEM_PATTERN = "^[\\p{L}\\p{N}\\p{M} ,.'\u2019()/&+%:\\-]*$";

    static ProfileDto from(UserProfile p) {
        return new ProfileDto(p.getName(), p.getAgeGroup(), p.getRegion(), p.getAdditionalNotes(),
                p.getCurrentDietPlan(),
                p.getFoodAllergies(), p.getIngredientAllergies(), p.getSkinSensitivities(), p.getOtherSensitivities(), p.getHealthConsiderations(), p.getDietaryRestrictions(), p.getDietaryPreferences(), p.getPreferredIngredients(), p.getAvoidIngredients(), p.getOtherPreferences(),
                p.getCrueltyFree(), p.getOrganic(), p.getFragranceFree(), p.isShareHealthWithAi(),
                p.getUpdatedAt());
    }
}
