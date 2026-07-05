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
     * A blank/null search returns all approved coaches.
     * specialtyId = null skips the specialty filter.
     * onlineOnly = true restricts to coaches who offer online sessions.
     */
    @Query("""
            SELECT DISTINCT c FROM CoachProfile c
            WHERE c.approvalStatus = 'APPROVED'
              AND (
                :search IS NULL OR :search = ''
                OR LOWER(c.user.fullName) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(c.city)          LIKE LOWER(CONCAT('%', :search, '%'))
              )
              AND (
                :specialtyId IS NULL
                OR EXISTS (SELECT 1 FROM c.specialties s WHERE s.id = :specialtyId)
              )
              AND (:onlineOnly = false OR c.offersOnline = true)
            ORDER BY c.user.fullName ASC
            """)
    List<CoachProfile> search(
            @Param("search")      String  search,
            @Param("specialtyId") Long    specialtyId,
            @Param("onlineOnly")  boolean onlineOnly);
}
