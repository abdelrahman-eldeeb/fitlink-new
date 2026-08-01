package com.example.fitlink.gym.repository;

import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface GymRepository extends JpaRepository<Gym, Long> {

    Optional<Gym> findByManagerId(Long managerId);

    List<Gym> findByApprovalStatus(ApprovalStatus status);

    /** City is an independent Refine filter (AND), not folded into the
     *  free-text name search (OR) - see CoachProfileRepository.search for
     *  the same split. classTypeId matches gyms that have at least one
     *  active class of that session type, the same "does this profile
     *  offer X" EXISTS pattern used for coach specialties. */
    @Query("""
            SELECT DISTINCT g FROM Gym g
            WHERE g.approvalStatus = 'APPROVED'
              AND (:search = '' OR LOWER(g.businessName) LIKE :namePattern)
              AND (:cityPattern IS NULL OR LOWER(g.city) LIKE :cityPattern)
              AND (
                :classTypeId IS NULL
                OR EXISTS (
                    SELECT 1 FROM ClassSchedule cs
                    WHERE cs.gym = g AND cs.sessionType.id = :classTypeId AND cs.isActive = true
                )
              )
            """)
    List<Gym> search(
            @Param("search")      String search,
            @Param("namePattern") String namePattern,
            @Param("cityPattern") String cityPattern,
            @Param("classTypeId") Long classTypeId);
}
