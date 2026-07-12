package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Query("SELECT b FROM Booking b WHERE b.client.id = :clientId ORDER BY b.scheduledStart DESC")
    List<Booking> findByClientIdOrderByScheduledStartDesc(@Param("clientId") Long clientId);

    @Query("SELECT b FROM Booking b WHERE b.coach.id = :coachId ORDER BY b.scheduledStart DESC")
    List<Booking> findByCoachIdOrderByScheduledStartDesc(@Param("coachId") Long coachId);

    /**
     * Used by WorkoutPlanServiceImpl which passes "ONLINE" as a plain String.
     * Native SQL bypasses Hibernate 6's enum-type inference on the JPQL
     * b.sessionType = :sessionType comparison (which would reject a String param).
     */
    @Query(value = "SELECT CASE WHEN COUNT(*) > 0 THEN TRUE ELSE FALSE END " +
                   "FROM bookings " +
                   "WHERE coach_profile_id = :coachId " +
                   "  AND client_profile_id = :clientId " +
                   "  AND session_type = :sessionType",
           nativeQuery = true)
    boolean existsByCoachIdAndClientIdAndSessionType(
            @Param("coachId")      Long   coachId,
            @Param("clientId")     Long   clientId,
            @Param("sessionType")  String sessionType);

    /**
     * One-session-per-day rule: check the full day range with LocalDateTime
     * so we avoid CAST() which is non-standard JPQL.
     * dayStart = slotDate.atStartOfDay(), dayEnd = dayStart.plusDays(1)
     */
    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.client.id        = :clientId
              AND b.coach.id         = :coachId
              AND b.scheduledStart  >= :dayStart
              AND b.scheduledStart   < :dayEnd
              AND b.status          <> 'CANCELLED'
            """)
    boolean existsByClientIdAndCoachIdBetween(
            @Param("clientId")  Long          clientId,
            @Param("coachId")   Long          coachId,
            @Param("dayStart")  LocalDateTime dayStart,
            @Param("dayEnd")    LocalDateTime dayEnd);

    /**
     * Assessment-only-for-new-clients rule.
     * Comparing b.status to the string literal 'COMPLETED' works with
     * @Enumerated(EnumType.STRING) in Hibernate 6.
     */
    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.client.id = :clientId
              AND b.coach.id  = :coachId
              AND b.status    = 'COMPLETED'
            """)
    boolean hasCompletedSessionWithCoach(
            @Param("clientId") Long clientId,
            @Param("coachId")  Long coachId);
}
