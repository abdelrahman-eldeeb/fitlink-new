package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.SessionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Query("SELECT b FROM Booking b WHERE b.client.id = :clientProfileId ORDER BY b.scheduledStart DESC")
    List<Booking> findByClientIdOrderByScheduledStartDesc(@Param("clientProfileId") Long clientProfileId);

    @Query("SELECT b FROM Booking b WHERE b.coach.id = :coachProfileId ORDER BY b.scheduledStart DESC")
    List<Booking> findByCoachIdOrderByScheduledStartDesc(@Param("coachProfileId") Long coachProfileId);

    /**
     * Workout-plan online-only guard. The 3rd param in the original method
     * was String but sessionType on the entity is an enum — JPQL compares
     * against the enum literal directly.
     */
    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.coach.id    = :coachProfileId
              AND b.client.id   = :clientProfileId
              AND b.sessionType = :sessionType
            """)
    boolean existsByCoachIdAndClientIdAndSessionType(
            @Param("coachProfileId") Long coachProfileId,
            @Param("clientProfileId") Long clientProfileId,
            @Param("sessionType") SessionType sessionType);
}
