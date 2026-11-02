package com.labellens.label_lens_backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;

@RestController
@CrossOrigin(origins = "http://localhost:5173")
public class AnalyzeController {

    private final GeminiService geminiService;
    private final ScanHistoryRepository scanHistoryRepository;
    private final ObjectMapper objectMapper;

    public AnalyzeController(
            GeminiService geminiService,
            ScanHistoryRepository scanHistoryRepository,
            ObjectMapper objectMapper
    ) {
        this.geminiService = geminiService;
        this.scanHistoryRepository = scanHistoryRepository;
        this.objectMapper = objectMapper;
    }

    @PostMapping(
            value = "/api/analyze",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public AnalyzeResponse analyze(
            @RequestParam("image") MultipartFile image,

            @RequestParam("audience")
            String audience,

            @RequestParam(
                    value = "dietaryPreference",
                    defaultValue = "none"
            )
            String dietaryPreference,

            @RequestParam(
                    value = "allergies",
                    defaultValue = ""
            )
            String allergies
    ) {

        // ==========================================
        // 1. VALIDATE IMAGE
        // ==========================================

        if (image == null || image.isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please upload a product image."
            );
        }

        if (image.getContentType() == null
                || !image.getContentType()
                .startsWith("image/")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only image files are allowed."
            );
        }

        // ==========================================
        // 2. VALIDATE AUDIENCE
        // ==========================================

        String normalizedAudience =
                audience == null
                        ? ""
                        : audience
                        .toLowerCase(Locale.ROOT)
                        .trim();

        if (!Set.of(
                "adult",
                "kids",
                "elder"
        ).contains(normalizedAudience)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid audience. Use adult, kids, or elder."
            );
        }

        try {

            // ==========================================
            // 3. SEND IMAGE TO GROK
            //
            // GeminiService is just the class name.
            // Internally it now calls Grok.
            // ==========================================

            String analysisJson =
                    geminiService.analyzeProduct(
                            image,
                            normalizedAudience,
                            dietaryPreference,
                            allergies
                    );

            // ==========================================
            // 4. PARSE AI RESPONSE
            // ==========================================

            JsonNode analysis =
                    objectMapper.readTree(
                            analysisJson
                    );

            // ==========================================
            // 5. GET BASIC INFORMATION
            // ==========================================

            String productName =
                    analysis
                            .path("productName")
                            .asText(
                                    "Product name not visible"
                            );

            int safetyScore =
                    analysis
                            .path("safetyScore")
                            .asInt(0);

            // ==========================================
            // 6. CONVERT IMAGE TO BASE64
            // ==========================================

            String imageData =
                    "data:"
                            + image.getContentType()
                            + ";base64,"
                            + Base64
                            .getEncoder()
                            .encodeToString(
                                    image.getBytes()
                            );

            // ==========================================
            // 7. CREATE SCAN HISTORY RECORD
            // ==========================================

            ScanHistory scan =
                    new ScanHistory();

            scan.setProductName(
                    productName
            );

            scan.setSafetyScore(
                    safetyScore
            );

            scan.setAudience(
                    normalizedAudience
            );

            scan.setAnalysisJson(
                    analysisJson
            );

            scan.setImageData(
                    imageData
            );

            scan.setScannedAt(
                    LocalDateTime.now()
            );

            // ==========================================
            // 8. SAVE TO H2
            // ==========================================

            ScanHistory savedScan =
                    scanHistoryRepository.save(
                            scan
                    );

            System.out.println(
                    "Scan saved successfully. ID = "
                            + savedScan.getId()
            );

            // ==========================================
            // 9. SEND RESULT TO REACT
            // ==========================================

            return new AnalyzeResponse(
                    savedScan.getId(),
                    analysis
            );

        } catch (ResponseStatusException e) {

            throw e;

        } catch (IllegalArgumentException e) {

            e.printStackTrace();

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    e.getMessage()
            );

        } catch (IllegalStateException e) {

            e.printStackTrace();

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    e.getMessage()
            );

        } catch (Exception e) {

            e.printStackTrace();

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Product analysis failed."
            );
        }
    }

    public record AnalyzeResponse(
            Long scanId,
            JsonNode analysis
    ) {}
}

