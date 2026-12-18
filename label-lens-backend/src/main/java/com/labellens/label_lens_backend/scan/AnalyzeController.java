package com.labellens.label_lens_backend.scan;

import com.labellens.label_lens_backend.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
public class AnalyzeController {

    private final ScanService scanService;
    private final AnalysisRateLimiter rateLimiter;

    public AnalyzeController(ScanService scanService, AnalysisRateLimiter rateLimiter) {
        this.scanService = scanService;
        this.rateLimiter = rateLimiter;
    }

    /**
     * Analyses user-verified label text for the signed-in user and saves it to their history.
     * Returns 201 with the complete, validated scan; 429 (with Retry-After) when the per-user limit applies.
     */
    @PostMapping(value = "/api/analyze", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ScanDtos.ScanDetail> analyze(@AuthenticationPrincipal AuthenticatedUser user,
                                                       @Valid @RequestBody AnalyzeRequest request) {
        ScanDtos.ScanDetail scan = scanService.analyze(user.id(), request);
        return ResponseEntity.created(URI.create("/api/scans/" + scan.id())).body(scan);
    }

    /** Lets the UI show a countdown before the next analysis is allowed. */
    @GetMapping("/api/analyze/rate-limit")
    public AnalysisRateLimiter.Status rateLimit(@AuthenticationPrincipal AuthenticatedUser user) {
        return rateLimiter.status(user.id());
    }
}
