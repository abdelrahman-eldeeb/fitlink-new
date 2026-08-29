package com.example.fitlink.nutrition.repository;

import com.example.fitlink.nutrition.model.DietPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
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

    /** How many plans this coach has started for this client since midnight.
     *
     *  <p>The daily cap counts creations, not saves: a coach gets one new plan
     *  per client per calendar day, and may keep editing the one they wrote.
     *  Blocking edits would make a typo uncorrectable until tomorrow, which
     *  punishes care rather than volume.
     *
     *  <p>Bounded by createdAt rather than planDate on purpose — the cap is on
     *  the act of writing, so writing tomorrow's plan today spends today's
     *  allowance. That is what makes it reset at midnight rather than roll. */
    @Query("SELECT COUNT(p) FROM DietPlan p WHERE p.coach.id = :coachId "
            + "AND p.client.id = :clientId AND p.createdAt >= :since")
    long countCreatedByCoachForClientSince(@Param("coachId") Long coachId,
                                           @Param("clientId") Long clientId,
                                           @Param("since") LocalDateTime since);
}
