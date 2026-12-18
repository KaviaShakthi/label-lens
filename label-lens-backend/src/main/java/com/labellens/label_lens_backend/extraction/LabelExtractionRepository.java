package com.labellens.label_lens_backend.extraction;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

public interface LabelExtractionRepository extends JpaRepository<LabelExtraction, Long> {

    /** Ownership is part of the lookup: another user's extraction is indistinguishable from a missing one. */
    @Query("select e from LabelExtraction e where e.publicId = :publicId and e.user.id = :userId")
    Optional<LabelExtraction> findOwned(String publicId, Long userId);

    @Modifying
    @Transactional
    @Query("delete from LabelExtraction e where e.expiresAt < :now")
    int deleteExpired(Instant now);

    @Modifying
    @Transactional
    @Query("delete from LabelExtraction e where e.user.id = :userId")
    int deleteAllForUser(Long userId);
}
