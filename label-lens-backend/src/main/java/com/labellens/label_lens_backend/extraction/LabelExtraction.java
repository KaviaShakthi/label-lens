package com.labellens.label_lens_backend.extraction;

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

/** One processed upload: OCR result (always preserved) and, if OCR failed, the vision transcription. */
@Entity
@Table(name = "label_extractions")
public class LabelExtraction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 36)
    private String publicId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    /** label | packaging */
    @Column(nullable = false, length = 20)
    private String role;

    /** ocr | vision */
    @Column(nullable = false, length = 20)
    private String method;

    @Column(length = 40)
    private String ocrEngine;

    @Column(nullable = false, length = 30)
    private String ocrStatus;

    private Double ocrConfidence;

    @Lob
    @Column(length = Length.LONG32)
    private String ocrText;

    @Column(length = 40)
    private String visionProvider;

    @Column(length = 100)
    private String visionModel;

    @Column(length = 30)
    private String visionStatus;

    @Column(length = 255)
    private String productName;

    @Lob
    @Column(length = Length.LONG32)
    private String ingredientsText;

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

    @Lob
    @Column(length = Length.LONG32)
    private String otherText;

    @Lob
    @Column(length = Length.LONG32)
    private String qualityNotes;

    @Lob
    @Column(length = Length.LONG32)
    private byte[] imageJpeg;

    @Column(length = 64)
    private String imageSha256;

    private Integer imageWidth;

    private Integer imageHeight;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant expiresAt;

    private Long usedInScanId;

    public Long getId() { return id; }
    public String getPublicId() { return publicId; }
    public void setPublicId(String publicId) { this.publicId = publicId; }
    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }
    public String getOcrEngine() { return ocrEngine; }
    public void setOcrEngine(String ocrEngine) { this.ocrEngine = ocrEngine; }
    public String getOcrStatus() { return ocrStatus; }
    public void setOcrStatus(String ocrStatus) { this.ocrStatus = ocrStatus; }
    public Double getOcrConfidence() { return ocrConfidence; }
    public void setOcrConfidence(Double ocrConfidence) { this.ocrConfidence = ocrConfidence; }
    public String getOcrText() { return ocrText; }
    public void setOcrText(String ocrText) { this.ocrText = ocrText; }
    public String getVisionProvider() { return visionProvider; }
    public void setVisionProvider(String visionProvider) { this.visionProvider = visionProvider; }
    public String getVisionModel() { return visionModel; }
    public void setVisionModel(String visionModel) { this.visionModel = visionModel; }
    public String getVisionStatus() { return visionStatus; }
    public void setVisionStatus(String visionStatus) { this.visionStatus = visionStatus; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
    public String getIngredientsText() { return ingredientsText; }
    public void setIngredientsText(String ingredientsText) { this.ingredientsText = ingredientsText; }
    public String getNutritionText() { return nutritionText; }
    public void setNutritionText(String nutritionText) { this.nutritionText = nutritionText; }
    public String getAllergenText() { return allergenText; }
    public void setAllergenText(String allergenText) { this.allergenText = allergenText; }
    public String getWarningsText() { return warningsText; }
    public void setWarningsText(String warningsText) { this.warningsText = warningsText; }
    public String getManufacturerText() { return manufacturerText; }
    public void setManufacturerText(String manufacturerText) { this.manufacturerText = manufacturerText; }
    public String getOtherText() { return otherText; }
    public void setOtherText(String otherText) { this.otherText = otherText; }
    public String getQualityNotes() { return qualityNotes; }
    public void setQualityNotes(String qualityNotes) { this.qualityNotes = qualityNotes; }
    public byte[] getImageJpeg() { return imageJpeg; }
    public void setImageJpeg(byte[] imageJpeg) { this.imageJpeg = imageJpeg; }
    public String getImageSha256() { return imageSha256; }
    public void setImageSha256(String imageSha256) { this.imageSha256 = imageSha256; }
    public Integer getImageWidth() { return imageWidth; }
    public void setImageWidth(Integer imageWidth) { this.imageWidth = imageWidth; }
    public Integer getImageHeight() { return imageHeight; }
    public void setImageHeight(Integer imageHeight) { this.imageHeight = imageHeight; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Long getUsedInScanId() { return usedInScanId; }
    public void setUsedInScanId(Long usedInScanId) { this.usedInScanId = usedInScanId; }

    public LabelFields fields() {
        return new LabelFields(productName, ingredientsText, nutritionText, allergenText, warningsText, manufacturerText,
                otherText);
    }

    public void applyFields(LabelFields fields) {
        productName = fields.productName() == null ? null : com.labellens.label_lens_backend.common.TextUtils.truncate(fields.productName(), 255);
        ingredientsText = fields.ingredients();
        nutritionText = fields.nutrition();
        allergenText = fields.allergens();
        warningsText = fields.warnings();
        manufacturerText = fields.manufacturer();
        otherText = fields.other();
    }
}
