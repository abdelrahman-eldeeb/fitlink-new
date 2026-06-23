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
     * US-03a — client discovery by location, specialty, and online availability.
     * Any filter parameter may be null to skip that condition.
     *
     * Why @Query instead of a derived method name like the others above?
     * Because the logic here is conditional ("only filter by city if a
     * city was actually passed in") - that can't be expressed by a method
     * name alone, so we drop down to JPQL (Java Persistence Query Language -
     * SQL-like, but written against entity field names instead of column
     * names, e.g. "c.approvalStatus" not "approval_status").
     *
     * LEFT JOIN c.specialties s walks the many-to-many join table so we can
     * filter by specialty without requiring a coach to have one.
     */
    @Query("""
            SELECT DISTINCT c FROM CoachProfile c
            LEFT JOIN c.specialties s
            WHERE c.approvalStatus = com.example.fitlink.common.model.ApprovalStatus.APPROVED
              AND (:city IS NULL OR c.city = :city)
              AND (:onlineOnly = FALSE OR c.offersOnline = TRUE)
              AND (:specialtyId IS NULL OR s.id = :specialtyId)
            """)
    // @Param binds each method parameter to the :namedPlaceholder of the
    // same name in the query string above.
    List<CoachProfile> search(
            @Param("city") String city,
            @Param("onlineOnly") boolean onlineOnly,
            @Param("specialtyId") Long specialtyId
    );
}
