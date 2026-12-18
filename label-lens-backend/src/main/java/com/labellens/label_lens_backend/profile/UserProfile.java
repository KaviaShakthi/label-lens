package com.labellens.label_lens_backend.profile;

import com.labellens.label_lens_backend.auth.AppUser;
import com.labellens.label_lens_backend.common.StringListConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.hibernate.Length;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Optional personal preferences used to personalise analyses. Every field is optional. */
@Entity
@Table(name = "user_profiles")
public class UserProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private AppUser user;

    @Column(length = 80)
    private String name;

    @Column(length = 40)
    private String ageGroup;

    @Column(length = 80)
    private String region;

    @Column(length = 500)
    private String additionalNotes;

    @Column(length = 200)
    private String currentDietPlan;

    @Lob
    @Convert(converter = StringListConverter.class)
    @Column(length = Length.LONG32)
    private List<String> foodAllergies = new ArrayList<>();

    @Lob
    @Convert(converter = StringListConverter.class)
    @Column(length = Length.LONG32)
    private List<String> ingredientAllergies = new ArrayList<>();

    @Lob
    @Convert(converter = StringListConverter.class)
    @Column(length = Length.LONG32)
    private List<String> skinSensitivities = new ArrayList<>();

    @Lob
    @Convert(converter = StringListConverter.class)
    @Column(length = Length.LONG32)
    private List<String> otherSensitivities = new ArrayList<>();

    @Lob
    @Convert(converter = StringListConverter.class)
    @Column(length = Length.LONG32)
    private List<String> healthConsiderations = new ArrayList<>();

    @Lob
    @Convert(converter = StringListConverter.class)
    @Column(length = Length.LONG32)
    private List<String> dietaryRestrictions = new ArrayList<>();

    @Lob
    @Convert(converter = StringListConverter.class)
    @Column(length = Length.LONG32)
    private List<String> dietaryPreferences = new ArrayList<>();

    @Lob
    @Convert(converter = StringListConverter.class)
    @Column(length = Length.LONG32)
    private List<String> preferredIngredients = new ArrayList<>();

    @Lob
    @Convert(converter = StringListConverter.class)
    @Column(length = Length.LONG32)
    private List<String> avoidIngredients = new ArrayList<>();

    @Lob
    @Convert(converter = StringListConverter.class)
    @Column(length = Length.LONG32)
    private List<String> otherPreferences = new ArrayList<>();

    private Boolean crueltyFree;
    private Boolean organic;
    private Boolean fragranceFree;

    /** When false, health considerations are stored but never sent to the AI provider. */
    @Column(nullable = false)
    private boolean shareHealthWithAi = true;

    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public AppUser getUser() {
        return user;
    }

    public void setUser(AppUser user) {
        this.user = user;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getAgeGroup() {
        return ageGroup;
    }

    public void setAgeGroup(String ageGroup) {
        this.ageGroup = ageGroup;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public String getAdditionalNotes() {
        return additionalNotes;
    }

    public void setAdditionalNotes(String additionalNotes) {
        this.additionalNotes = additionalNotes;
    }

    public String getCurrentDietPlan() {
        return currentDietPlan;
    }

    public void setCurrentDietPlan(String currentDietPlan) {
        this.currentDietPlan = currentDietPlan;
    }

    public List<String> getFoodAllergies() {
        return foodAllergies;
    }

    public void setFoodAllergies(List<String> foodAllergies) {
        this.foodAllergies = foodAllergies == null ? new ArrayList<>() : new ArrayList<>(foodAllergies);
    }

    public List<String> getIngredientAllergies() {
        return ingredientAllergies;
    }

    public void setIngredientAllergies(List<String> ingredientAllergies) {
        this.ingredientAllergies = ingredientAllergies == null ? new ArrayList<>() : new ArrayList<>(ingredientAllergies);
    }

    public List<String> getSkinSensitivities() {
        return skinSensitivities;
    }

    public void setSkinSensitivities(List<String> skinSensitivities) {
        this.skinSensitivities = skinSensitivities == null ? new ArrayList<>() : new ArrayList<>(skinSensitivities);
    }

    public List<String> getOtherSensitivities() {
        return otherSensitivities;
    }

    public void setOtherSensitivities(List<String> otherSensitivities) {
        this.otherSensitivities = otherSensitivities == null ? new ArrayList<>() : new ArrayList<>(otherSensitivities);
    }

    public List<String> getHealthConsiderations() {
        return healthConsiderations;
    }

    public void setHealthConsiderations(List<String> healthConsiderations) {
        this.healthConsiderations = healthConsiderations == null ? new ArrayList<>() : new ArrayList<>(healthConsiderations);
    }

    public List<String> getDietaryRestrictions() {
        return dietaryRestrictions;
    }

    public void setDietaryRestrictions(List<String> dietaryRestrictions) {
        this.dietaryRestrictions = dietaryRestrictions == null ? new ArrayList<>() : new ArrayList<>(dietaryRestrictions);
    }

    public List<String> getDietaryPreferences() {
        return dietaryPreferences;
    }

    public void setDietaryPreferences(List<String> dietaryPreferences) {
        this.dietaryPreferences = dietaryPreferences == null ? new ArrayList<>() : new ArrayList<>(dietaryPreferences);
    }

    public List<String> getPreferredIngredients() {
        return preferredIngredients;
    }

    public void setPreferredIngredients(List<String> preferredIngredients) {
        this.preferredIngredients = preferredIngredients == null ? new ArrayList<>() : new ArrayList<>(preferredIngredients);
    }

    public List<String> getAvoidIngredients() {
        return avoidIngredients;
    }

    public void setAvoidIngredients(List<String> avoidIngredients) {
        this.avoidIngredients = avoidIngredients == null ? new ArrayList<>() : new ArrayList<>(avoidIngredients);
    }

    public List<String> getOtherPreferences() {
        return otherPreferences;
    }

    public void setOtherPreferences(List<String> otherPreferences) {
        this.otherPreferences = otherPreferences == null ? new ArrayList<>() : new ArrayList<>(otherPreferences);
    }

    public Boolean getCrueltyFree() {
        return crueltyFree;
    }

    public void setCrueltyFree(Boolean crueltyFree) {
        this.crueltyFree = crueltyFree;
    }

    public Boolean getOrganic() {
        return organic;
    }

    public void setOrganic(Boolean organic) {
        this.organic = organic;
    }

    public Boolean getFragranceFree() {
        return fragranceFree;
    }

    public void setFragranceFree(Boolean fragranceFree) {
        this.fragranceFree = fragranceFree;
    }

    public boolean isShareHealthWithAi() {
        return shareHealthWithAi;
    }

    public void setShareHealthWithAi(boolean shareHealthWithAi) {
        this.shareHealthWithAi = shareHealthWithAi;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
