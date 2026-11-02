package com.labellens.label_lens_backend;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "scan_history")
public class ScanHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String productName;

    private Integer safetyScore;

    @Column(nullable = false)
    private String audience;

    @Lob
    @Column(columnDefinition = "CLOB")
    private String analysisJson;

    @Lob
    @Column(columnDefinition = "CLOB")
    private String imageData;

    @Column(nullable = false)
    private LocalDateTime scannedAt;


    // -------------------------
    // Getters
    // -------------------------

    public Long getId() {
        return id;
    }

    public String getProductName() {
        return productName;
    }

    public Integer getSafetyScore() {
        return safetyScore;
    }

    public String getAudience() {
        return audience;
    }

    public String getAnalysisJson() {
        return analysisJson;
    }

    public String getImageData() {
        return imageData;
    }

    public LocalDateTime getScannedAt() {
        return scannedAt;
    }


    // -------------------------
    // Setters
    // -------------------------

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public void setSafetyScore(Integer safetyScore) {
        this.safetyScore = safetyScore;
    }

    public void setAudience(String audience) {
        this.audience = audience;
    }

    public void setAnalysisJson(String analysisJson) {
        this.analysisJson = analysisJson;
    }

    public void setImageData(String imageData) {
        this.imageData = imageData;
    }

    public void setScannedAt(LocalDateTime scannedAt) {
        this.scannedAt = scannedAt;
    }
}