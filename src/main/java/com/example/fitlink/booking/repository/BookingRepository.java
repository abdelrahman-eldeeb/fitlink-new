package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.Booking;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    List<Booking> findByClientIdOrderByScheduledStartDesc(Long clientProfileId);

    List<Booking> findByCoachIdOrderByScheduledStartDesc(Long coachProfileId);

    /** Used by WorkoutPlanService to enforce online-sessions-only rule. */
    boolean existsByCoachIdAndClientIdAndSessionType(
            Long coachProfileId, Long clientProfileId, String sessionType);
}
