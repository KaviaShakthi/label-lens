package com.labellens.label_lens_backend;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ScanHistoryRepository
        extends JpaRepository<ScanHistory, Long> {
}
