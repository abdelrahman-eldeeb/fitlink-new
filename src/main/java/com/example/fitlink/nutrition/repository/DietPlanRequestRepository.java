package com.example.fitlink.nutrition.repository;

import com.example.fitlink.nutrition.model.DietPlanRequest;
import com.example.fitlink.nutrition.model.DietPlanRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DietPlanRequestRepository extends JpaRepository<DietPlanRequest, Long> {

    @Query("SELECT r FROM DietPlanRequest r WHERE r.client.id = :clientId ORDER BY r.planDate DESC")
    List<DietPlanRequest> findByClientId(@Param("clientId") Long clientId);

    /** Mirrors the partial unique index: DECLINED is not a live request, so a
     *  declined day is free to be asked for again. */
    @Query("SELECT r FROM DietPlanRequest r WHERE r.client.id = :clientId "
            + "AND r.planDate = :planDate AND r.status <> 'DECLINED'")
    Optional<DietPlanRequest> findLiveByClientIdAndPlanDate(@Param("clientId") Long clientId,
                                                            @Param("planDate") LocalDate planDate);

    /** The coach's inbox, soonest day first — the day nearest to arriving is
     *  the one they most need to write. */
    @Query("SELECT r FROM DietPlanRequest r WHERE r.coach.id = :coachId AND r.status = :status "
            + "ORDER BY r.planDate ASC")
    List<DietPlanRequest> findByCoachIdAndStatus(@Param("coachId") Long coachId,
                                                 @Param("status") DietPlanRequestStatus status);

    @Query("SELECT r FROM DietPlanRequest r WHERE r.coach.id = :coachId ORDER BY r.planDate DESC")
    List<DietPlanRequest> findByCoachId(@Param("coachId") Long coachId);
}
