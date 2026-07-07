package com.example.fitlink.user.repository;

import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.user.model.CoachProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CoachProfileRepository extends JpaRepository<CoachProfile, Long> {

    Optional<CoachProfile> findByUserId(Long userId);

    List<CoachProfile> findByApprovalStatus(ApprovalStatus status);

    /**
     * Case-insensitive partial match on coach name OR city.
     * searchPattern must be pre-built with % wildcards, e.g. "%omar%".
     * Passing the pattern from Java (not inside JPQL CONCAT) avoids
     * Hibernate 6 issues with LOWER(CONCAT(...)) in LIKE expressions.
     * Explicit JOIN on user avoids implicit path traversal bugs in LIKE.
     */
    @Query("""
            SELECT DISTINCT c FROM CoachProfile c
            JOIN c.user u
            WHERE c.approvalStatus = 'APPROVED'
              AND (
                :search = ''
                OR LOWER(u.fullName) LIKE :pattern
                OR LOWER(c.city)     LIKE :pattern
              )
              AND (
                :specialtyId IS NULL
                OR EXISTS (SELECT 1 FROM c.specialties s WHERE s.id = :specialtyId)
              )
              AND (:onlineOnly = false OR c.offersOnline = true)
            ORDER BY u.fullName ASC
            """)
    List<CoachProfile> search(
            @Param("search")      String  search,
            @Param("pattern")     String  pattern,
            @Param("specialtyId") Long    specialtyId,
            @Param("onlineOnly")  boolean onlineOnly);
}
