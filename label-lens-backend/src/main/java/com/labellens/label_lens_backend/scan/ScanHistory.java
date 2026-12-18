package com.labellens.label_lens_backend.scan;

import com.labellens.label_lens_backend.auth.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.Length;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * A saved product analysis. The original columns are kept unchanged; the new
 * columns are nullable additions so existing H2 data remains readable.
 * Rows created before accounts existed have no user and are not exposed by the API.
 */
@Entity
@Table(name = "scan_history")
public class ScanHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // ---- original columns ----
    @Column(nullable = false)
    private String productName;

    /** Legacy 0-100 score from the original prompt; new analyses leave it null. */
    private Integer safetyScore;

    @Column(nullable = false)
    private String audience;

    @Lob
    @Column(length = Length.LONG32)
    private String analysisJson;

    /** Compressed label photo (data URL) shown on the results page. */
    @Lob
    @Column(length = Length.LONG32)
    private String imageData;

    @Column(nullable = false)
    private LocalDateTime scannedAt;

    // ---- added columns ----
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @Column(length = 30)
    private String category;

    @Lob
    @Column(length = Length.LONG32)
    private String ingredientsText;

    @Lob
    @Column(length = Length.LONG32)
    private String otherLabelText;

    @Column(length = 32)
    private String barcode;

    @Column(length = 20)
    private String textSource;

    private Integer ocrConfidence;

    @Column(length = 40)
    private String suitabilityStatus;

    private Integer harmfulCount;

    private Integer concernCount;

    @Lob
    @Column(length = Length.LONG32)
    private String thumbnailData;

    @Lob
    @Column(length = Length.LONG32)
    private String alternativesJson;

    @Column(length = 1000)
    private String profileFieldsUsed;

    @Column(length = 100)
    private String modelUsed;

    private Integer schemaVersion;

    private Instant createdAt;

    // ---- OCR-first extraction and provider tracking ----
    /** ocr | vision | manual | database | legacy */
    @Column(length = 20)
    private String extractionMethod;

    /** Text exactly as returned by OCR / vision extraction, before the user's corrections. */
    @Lob
    @Column(length = Length.LONG32)
    private String rawExtractedText;

    @Lob
    @Column(length = Length.LONG32)
    private String nutritionText;

    @Lob
    @Column(length = Length.LONG32)
    private String allergenText;

    @Lob
    @Column(length = Length.LONG32)
    private String warningsText;

    @Lob
    @Column(length = Length.LONG32)
    private String manufacturerText;

    @Column(length = 40)
    private String llmProvider;

    private Boolean llmFallbackUsed;

    public Long getId() {
        return id;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public Integer getSafetyScore() {
        return safetyScore;
    }

    public void setSafetyScore(Integer safetyScore) {
        this.safetyScore = safetyScore;
    }

    public String getAudience() {
        return audience;
    }

    public void setAudience(String audience) {
        this.audience = audience;
    }

    public String getAnalysisJson() {
        return analysisJson;
    }

    public void setAnalysisJson(String analysisJson) {
        this.analysisJson = analysisJson;
    }

    public String getImageData() {
        return imageData;
    }

    public void setImageData(String imageData) {
        this.imageData = imageData;
    }

    public LocalDateTime getScannedAt() {
        return scannedAt;
    }

    public void setScannedAt(LocalDateTime scannedAt) {
        this.scannedAt = scannedAt;
    }

    public AppUser getUser() {
        return user;
    }

    public void setUser(AppUser user) {
        this.user = user;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getIngredientsText() {
        return ingredientsText;
    }

    public void setIngredientsText(String ingredientsText) {
        this.ingredientsText = ingredientsText;
    }

    public String getOtherLabelText() {
        return otherLabelText;
    }

    public void setOtherLabelText(String otherLabelText) {
        this.otherLabelText = otherLabelText;
    }

    public String getBarcode() {
        return barcode;
    }

    public void setBarcode(String barcode) {
        this.barcode = barcode;
    }

    public String getTextSource() {
        return textSource;
    }

    public void setTextSource(String textSource) {
        this.textSource = textSource;
    }

    public Integer getOcrConfidence() {
        return ocrConfidence;
    }

    public void setOcrConfidence(Integer ocrConfidence) {
        this.ocrConfidence = ocrConfidence;
    }

    public String getSuitabilityStatus() {
        return suitabilityStatus;
    }

    public void setSuitabilityStatus(String suitabilityStatus) {
        this.suitabilityStatus = suitabilityStatus;
    }

    public Integer getHarmfulCount() {
        return harmfulCount;
    }

    public void setHarmfulCount(Integer harmfulCount) {
        this.harmfulCount = harmfulCount;
    }

    public Integer getConcernCount() {
        return concernCount;
    }

    public void setConcernCount(Integer concernCount) {
        this.concernCount = concernCount;
    }

    public String getThumbnailData() {
        return thumbnailData;
    }

    public void setThumbnailData(String thumbnailData) {
        this.thumbnailData = thumbnailData;
    }

    public String getAlternativesJson() {
        return alternativesJson;
    }

    public void setAlternativesJson(String alternativesJson) {
        this.alternativesJson = alternativesJson;
    }

    public String getProfileFieldsUsed() {
        return profileFieldsUsed;
    }

    public void setProfileFieldsUsed(String profileFieldsUsed) {
        this.profileFieldsUsed = profileFieldsUsed;
    }

    public String getModelUsed() {
        return modelUsed;
    }

    public void setModelUsed(String modelUsed) {
        this.modelUsed = modelUsed;
    }

    public Integer getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(Integer schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getExtractionMethod() {
        return extractionMethod;
    }

    public void setExtractionMethod(String extractionMethod) {
        this.extractionMethod = extractionMethod;
    }

    public String getRawExtractedText() {
        return rawExtractedText;
    }

    public void setRawExtractedText(String rawExtractedText) {
        this.rawExtractedText = rawExtractedText;
    }

    public String getNutritionText() {
        return nutritionText;
    }

    public void setNutritionText(String nutritionText) {
        this.nutritionText = nutritionText;
    }

    public String getAllergenText() {
        return allergenText;
    }

    public void setAllergenText(String allergenText) {
        this.allergenText = allergenText;
    }

    public String getWarningsText() {
        return warningsText;
    }

    public void setWarningsText(String warningsText) {
        this.warningsText = warningsText;
    }

    public String getManufacturerText() {
        return manufacturerText;
    }

    public void setManufacturerText(String manufacturerText) {
        this.manufacturerText = manufacturerText;
    }

    public String getLlmProvider() {
        return llmProvider;
    }

    public void setLlmProvider(String llmProvider) {
        this.llmProvider = llmProvider;
    }

    public Boolean getLlmFallbackUsed() {
        return llmFallbackUsed;
    }

    public void setLlmFallbackUsed(Boolean llmFallbackUsed) {
        this.llmFallbackUsed = llmFallbackUsed;
    }
}
