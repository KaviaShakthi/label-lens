package com.labellens.label_lens_backend.scan;

import com.labellens.label_lens_backend.auth.AuthenticatedUser;
import com.labellens.label_lens_backend.products.AlternativesResult;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Scan history of the signed-in user. Other users' scans always return 404. */
@RestController
@RequestMapping("/api/scans")
public class ScanHistoryController {

    private final ScanService scanService;

    public ScanHistoryController(ScanService scanService) {
        this.scanService = scanService;
    }

    @GetMapping
    public List<ScanDtos.ScanSummary> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return scanService.list(user.id());
    }

    @GetMapping("/stats")
    public ScanDtos.ScanStats stats(@AuthenticationPrincipal AuthenticatedUser user) {
        return scanService.stats(user.id());
    }

    @GetMapping("/{id}")
    public ScanDtos.ScanDetail get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id) {
        return scanService.get(user.id(), id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id) {
        scanService.delete(user.id(), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteAll(@AuthenticationPrincipal AuthenticatedUser user) {
        scanService.deleteAll(user.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/alternatives")
    public AlternativesResult alternatives(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id,
                                           @RequestParam(defaultValue = "false") boolean refresh) {
        return scanService.alternatives(user.id(), id, refresh);
    }
}
