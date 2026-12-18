package com.labellens.label_lens_backend.extraction;

import com.labellens.label_lens_backend.auth.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Image upload -> OCR-first text extraction (vision fallback only when OCR fails). */
@RestController
public class ExtractionController {

    private final ExtractionService extractionService;

    public ExtractionController(ExtractionService extractionService) {
        this.extractionService = extractionService;
    }

    @PostMapping(value = "/api/extractions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ExtractionDtos.ExtractionResponse> extract(@AuthenticationPrincipal AuthenticatedUser user,
                                                                     @RequestPart("image") MultipartFile image,
                                                                     @RequestParam(defaultValue = "label") String role) {
        return ResponseEntity.status(HttpStatus.CREATED).body(extractionService.extract(user.id(), image, role));
    }

    @PostMapping("/api/extractions/{id}/vision")
    public ExtractionDtos.ExtractionResponse retryWithVision(@AuthenticationPrincipal AuthenticatedUser user,
                                                             @PathVariable String id) {
        return extractionService.retryWithVision(user.id(), id);
    }
}
