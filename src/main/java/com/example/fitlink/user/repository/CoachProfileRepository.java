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

    List<CoachProfile> findByAffiliatedGymId(Long gymId);

    /** US-58b — coaches auto-flagged after crossing the cancellation-strike threshold. */
    List<CoachProfile> findByFlaggedForReviewTrue();

    /**
     * Case-insensitive match: name is prefix-only (so typing "o" finds
     * "Omar" but not "Mohamed" - live-search-as-you-type needs this to
     * stay tight). City is now an independent Refine filter (AND), not
     * folded into the free-text search (OR) - so searching a coach's name
     * doesn't accidentally also match on their city, and vice versa.
     * Patterns must be pre-built with % wildcards, e.g. "omar%" / "%cairo%".
     * Passing the pattern from Java (not inside JPQL CONCAT) avoids
     * Hibernate 6 issues with LOWER(CONCAT(...)) in LIKE expressions.
     * Explicit JOIN on user avoids implicit path traversal bugs in LIKE.
     */
    @Query("""
            SELECT DISTINCT c FROM CoachProfile c
            JOIN c.user u
            WHERE c.approvalStatus = 'APPROVED'
              AND (:search = '' OR LOWER(u.fullName) LIKE :namePattern)
              AND (:cityPattern IS NULL OR LOWER(c.city) LIKE :cityPattern)
              AND (
                :specialtyId IS NULL
                OR EXISTS (SELECT 1 FROM c.specialties s WHERE s.id = :specialtyId)
              )
              AND (:onlineOnly = false OR c.offersOnline = true)
            """)
    List<CoachProfile> search(
            @Param("search")      String  search,
            @Param("namePattern") String  namePattern,
            @Param("cityPattern") String  cityPattern,
            @Param("specialtyId") Long    specialtyId,
            @Param("onlineOnly")  boolean onlineOnly);
}
