package com.example.fitlink.workout.repository;

import com.example.fitlink.workout.model.WorkoutPlanRequest;
import com.example.fitlink.workout.model.WorkoutPlanRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WorkoutPlanRequestRepository extends JpaRepository<WorkoutPlanRequest, Long> {

    /** The one-request-per-booking lookup, behind every write on both sides. */
    @Query("SELECT r FROM WorkoutPlanRequest r WHERE r.booking.id = :bookingId")
    Optional<WorkoutPlanRequest> findByBookingId(@Param("bookingId") Long bookingId);

    /** The coach's badge query: every session of theirs still waiting on a
     *  plan, in one call rather than one per booking card. */
    @Query("SELECT r FROM WorkoutPlanRequest r WHERE r.coach.id = :coachId AND r.status = :status "
            + "ORDER BY r.booking.scheduledStart ASC")
    List<WorkoutPlanRequest> findByCoachIdAndStatus(@Param("coachId") Long coachId,
                                                    @Param("status") WorkoutPlanRequestStatus status);

    @Query("SELECT r FROM WorkoutPlanRequest r WHERE r.client.id = :clientId "
            + "ORDER BY r.booking.scheduledStart DESC")
    List<WorkoutPlanRequest> findByClientId(@Param("clientId") Long clientId);
}
