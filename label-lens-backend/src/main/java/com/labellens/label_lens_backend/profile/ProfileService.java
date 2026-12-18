package com.labellens.label_lens_backend.profile;

import com.labellens.label_lens_backend.auth.AppUserRepository;
import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.common.InputSanitizer;
import com.labellens.label_lens_backend.common.TextUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Set;

@Service
public class ProfileService {

    static final Set<String> AGE_GROUPS = Set.of(
            "under-18", "18-24", "25-34", "35-44", "45-54", "55-64", "65-plus", "prefer-not-to-say");

    private final UserProfileRepository profiles;
    private final AppUserRepository users;

    public ProfileService(UserProfileRepository profiles, AppUserRepository users) {
        this.profiles = profiles;
        this.users = users;
    }

    @Transactional
    public UserProfile getOrCreate(Long userId) {
        return profiles.findByUserId(userId).orElseGet(() -> {
            UserProfile profile = new UserProfile();
            profile.setUser(users.findById(userId)
                    .orElseThrow(() -> ApiException.unauthorized("Your session is no longer valid.")));
            profile.setUpdatedAt(Instant.now());
            return profiles.save(profile);
        });
    }

    @Transactional
    public ProfileDto get(Long userId) {
        return ProfileDto.from(getOrCreate(userId));
    }

    @Transactional
    public ProfileDto update(Long userId, ProfileDto dto) {
        UserProfile profile = getOrCreate(userId);
        String ageGroup = TextUtils.trimToNull(dto.ageGroup());
        if (ageGroup != null && !AGE_GROUPS.contains(ageGroup)) {
            throw ApiException.badRequest("INVALID_AGE_GROUP", "Choose an age group from the list.");
        }
        profile.setName(InputSanitizer.clean(dto.name()));
        profile.setAgeGroup(ageGroup);
        profile.setRegion(InputSanitizer.clean(dto.region()));
        profile.setAdditionalNotes(InputSanitizer.clean(dto.additionalNotes()));
        profile.setCurrentDietPlan(InputSanitizer.clean(dto.currentDietPlan()));
        profile.setFoodAllergies(sanitize(dto.foodAllergies()));
        profile.setIngredientAllergies(sanitize(dto.ingredientAllergies()));
        profile.setSkinSensitivities(sanitize(dto.skinSensitivities()));
        profile.setOtherSensitivities(sanitize(dto.otherSensitivities()));
        profile.setHealthConsiderations(sanitize(dto.healthConsiderations()));
        profile.setDietaryRestrictions(sanitize(dto.dietaryRestrictions()));
        profile.setDietaryPreferences(sanitize(dto.dietaryPreferences()));
        profile.setPreferredIngredients(sanitize(dto.preferredIngredients()));
        profile.setAvoidIngredients(sanitize(dto.avoidIngredients()));
        profile.setOtherPreferences(sanitize(dto.otherPreferences()));
        profile.setCrueltyFree(dto.crueltyFree());
        profile.setOrganic(dto.organic());
        profile.setFragranceFree(dto.fragranceFree());
        profile.setShareHealthWithAi(dto.shareHealthWithAi() == null || dto.shareHealthWithAi());
        profile.setUpdatedAt(Instant.now());
        return ProfileDto.from(profile);
    }

    private static List<String> sanitize(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return TextUtils.cleanList(values.stream().map(InputSanitizer::clean).toList(), 30, 80);
    }

    /** Clears every stored preference while keeping the account. */
    @Transactional
    public ProfileDto clear(Long userId) {
        UserProfile profile = getOrCreate(userId);
        profile.setName(null);
        profile.setAgeGroup(null);
        profile.setRegion(null);
        profile.setAdditionalNotes(null);
        profile.setCurrentDietPlan(null);
        profile.setFoodAllergies(List.of());
        profile.setIngredientAllergies(List.of());
        profile.setSkinSensitivities(List.of());
        profile.setOtherSensitivities(List.of());
        profile.setHealthConsiderations(List.of());
        profile.setDietaryRestrictions(List.of());
        profile.setDietaryPreferences(List.of());
        profile.setPreferredIngredients(List.of());
        profile.setAvoidIngredients(List.of());
        profile.setOtherPreferences(List.of());
        profile.setCrueltyFree(null);
        profile.setOrganic(null);
        profile.setFragranceFree(null);
        profile.setShareHealthWithAi(true);
        profile.setUpdatedAt(Instant.now());
        return ProfileDto.from(profile);
    }
}
