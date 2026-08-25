package com.example.fitlink.nutrition.repository;

import com.example.fitlink.nutrition.model.DietPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DietPlanRepository extends JpaRepository<DietPlan, Long> {

    /** The client's whole history, newest day first. The three buckets are cut
     *  from this in the service — they are date arithmetic, not three queries. */
    @Query("SELECT p FROM DietPlan p WHERE p.client.id = :clientId ORDER BY p.planDate DESC")
    List<DietPlan> findByClientId(@Param("clientId") Long clientId);

    /** The one-plan-per-day lookup, behind every write on the client's side. */
    @Query("SELECT p FROM DietPlan p WHERE p.client.id = :clientId AND p.planDate = :planDate")
    Optional<DietPlan> findByClientIdAndPlanDate(@Param("clientId") Long clientId,
                                                 @Param("planDate") LocalDate planDate);

    /** What this coach has written, for their own screen. */
    @Query("SELECT p FROM DietPlan p WHERE p.coach.id = :coachId ORDER BY p.planDate DESC")
    List<DietPlan> findByCoachId(@Param("coachId") Long coachId);

    /** One client's plans as their coach sees them — the coach may only read
     *  the days they wrote, so the client's own logs stay out of this. */
    @Query("SELECT p FROM DietPlan p WHERE p.coach.id = :coachId AND p.client.id = :clientId "
            + "ORDER BY p.planDate DESC")
    List<DietPlan> findByCoachIdAndClientId(@Param("coachId") Long coachId,
                                            @Param("clientId") Long clientId);
}
