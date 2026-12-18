package com.labellens.label_lens_backend.profile;

import com.labellens.label_lens_backend.scan.ProductCategory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Selects only the profile information relevant to the product category.
 * Name, email and other account details are never included. Health
 * considerations are only included when the user allows it.
 */
@Component
public class ProfileContextBuilder {

    public ProfileContext build(UserProfile profile, ProductCategory category) {
        if (profile == null) {
            return ProfileContext.empty();
        }
        boolean ingested = category.isIngested();
        boolean topical = category.isTopical();

        Map<String, Object> data = new LinkedHashMap<>();
        List<String> used = new ArrayList<>();
        List<String> allergyTerms = new ArrayList<>();
        List<String> sensitivityTerms = new ArrayList<>();

        // Food allergens also matter for topical products (e.g. almond oil, wheat protein).
        put(data, used, "foodAllergies", "Food allergies", profile.getFoodAllergies());
        put(data, used, "ingredientAllergies", "Ingredient allergies", profile.getIngredientAllergies());
        allergyTerms.addAll(profile.getFoodAllergies());
        allergyTerms.addAll(profile.getIngredientAllergies());
        if (topical || category == ProductCategory.OTHER) {
            put(data, used, "skinSensitivities", "Skin sensitivities", profile.getSkinSensitivities());
            sensitivityTerms.addAll(profile.getSkinSensitivities());
        }
        put(data, used, "otherSensitivities", "Other sensitivities", profile.getOtherSensitivities());
        sensitivityTerms.addAll(profile.getOtherSensitivities());

        if (ingested || category == ProductCategory.OTHER) {
            put(data, used, "dietaryRestrictions", "Dietary restrictions", profile.getDietaryRestrictions());
            put(data, used, "dietaryPreferences", "Dietary preferences", profile.getDietaryPreferences());
            if (profile.getCurrentDietPlan() != null) {
                data.put("currentDietPlan", profile.getCurrentDietPlan());
                used.add("Current diet plan");
            }
        } else {
            // Vegan/vegetarian choices remain relevant for cosmetics and household products.
            List<String> ethical = profile.getDietaryPreferences().stream()
                    .filter(p -> p.toLowerCase().contains("vegan") || p.toLowerCase().contains("vegetarian"))
                    .toList();
            put(data, used, "dietaryPreferences", "Vegan/vegetarian preference", ethical);
        }

        if (profile.isShareHealthWithAi()) {
            put(data, used, "userReportedHealthConsiderations", "Health considerations",
                    profile.getHealthConsiderations());
        }

        put(data, used, "preferredIngredients", "Preferred ingredients", profile.getPreferredIngredients());
        put(data, used, "ingredientsToAvoid", "Ingredients to avoid", profile.getAvoidIngredients());

        Map<String, Object> productPreferences = new LinkedHashMap<>();
        if (Boolean.TRUE.equals(profile.getOrganic())) {
            productPreferences.put("prefersOrganic", true);
        }
        if (Boolean.TRUE.equals(profile.getCrueltyFree()) && category != ProductCategory.FOOD) {
            productPreferences.put("prefersCrueltyFree", true);
        }
        boolean fragranceFree = Boolean.TRUE.equals(profile.getFragranceFree()) && category != ProductCategory.FOOD;
        if (fragranceFree) {
            productPreferences.put("prefersFragranceFree", true);
        }
        if (!profile.getOtherPreferences().isEmpty()) {
            productPreferences.put("other", profile.getOtherPreferences());
        }
        if (!productPreferences.isEmpty()) {
            data.put("productPreferences", productPreferences);
            used.add("Product preferences");
        }
        if (profile.getAgeGroup() != null && !"prefer-not-to-say".equals(profile.getAgeGroup())) {
            data.put("ageGroup", profile.getAgeGroup());
            used.add("Age group");
        }
        if (profile.getAdditionalNotes() != null) {
            data.put("additionalNotes", profile.getAdditionalNotes());
            used.add("Additional notes");
        }
        return new ProfileContext(data, used, allergyTerms, sensitivityTerms, List.copyOf(profile.getAvoidIngredients()),
                fragranceFree, profile.getRegion());
    }

    private static void put(Map<String, Object> data, List<String> used, String key, String label, List<String> values) {
        if (values != null && !values.isEmpty()) {
            data.put(key, values);
            used.add(label);
        }
    }
}
