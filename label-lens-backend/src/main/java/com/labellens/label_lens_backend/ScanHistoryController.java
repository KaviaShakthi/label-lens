package com.labellens.label_lens_backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/scans")
@CrossOrigin(origins = "http://localhost:5173")
public class ScanHistoryController {

    private final ScanHistoryRepository repository;
    private final ObjectMapper objectMapper;

    public ScanHistoryController(
            ScanHistoryRepository repository,
            ObjectMapper objectMapper
    ) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    // Get all scanned products
    @GetMapping
    public List<ScanSummary> getAllScans() {

        return repository.findAll()
                .stream()
                .map(scan -> new ScanSummary(
                        scan.getId(),
                        scan.getProductName(),
                        scan.getSafetyScore(),
                        scan.getAudience(),
                        scan.getImageData(),
                        scan.getScannedAt()
                ))
                .toList();
    }

    // Get one complete scan
    @GetMapping(
            value = "/{id}",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ScanDetail getScan(
            @PathVariable Long id
    ) throws Exception {

        ScanHistory scan =
                repository.findById(id)
                        .orElseThrow(
                                () -> new RuntimeException(
                                        "Scan not found"
                                )
                        );

        JsonNode analysis =
                objectMapper.readTree(
                        scan.getAnalysisJson()
                );

        return new ScanDetail(
                scan.getId(),
                scan.getProductName(),
                scan.getSafetyScore(),
                scan.getAudience(),
                scan.getImageData(),
                scan.getScannedAt(),
                analysis
        );
    }

    // History list response
    public record ScanSummary(
            Long id,
            String productName,
            Integer safetyScore,
            String audience,
            String imageData,
            LocalDateTime scannedAt
    ) {}

    // Full scan response
    public record ScanDetail(
            Long id,
            String productName,
            Integer safetyScore,
            String audience,

            String imageData,
            LocalDateTime scannedAt,
            JsonNode analysis
    ) {}
}