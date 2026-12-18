package com.labellens.label_lens_backend.scan;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface ScanHistoryRepository extends JpaRepository<ScanHistory, Long> {

    /** Ownership is part of every lookup, so other users' scans are indistinguishable from missing ones. */
    Optional<ScanHistory> findByIdAndUserId(Long id, Long userId);

    @Query("select s from ScanHistory s where s.user.id = :userId order by s.scannedAt desc")
    List<ScanHistory> findAllForUser(Long userId);

    long countByUserId(Long userId);

    @Modifying
    @Transactional
    @Query("delete from ScanHistory s where s.user.id = :userId")
    int deleteAllForUser(Long userId);
}
