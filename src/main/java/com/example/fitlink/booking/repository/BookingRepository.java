package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Query("SELECT b FROM Booking b WHERE b.client.id = :clientId ORDER BY b.scheduledStart DESC")
    List<Booking> findByClientIdOrderByScheduledStartDesc(@Param("clientId") Long clientId);

    @Query("SELECT b FROM Booking b WHERE b.coach.id = :coachId ORDER BY b.scheduledStart DESC")
    List<Booking> findByCoachIdOrderByScheduledStartDesc(@Param("coachId") Long coachId);

    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.client.id = :clientId
              AND b.coach.id  = :coachId
              AND b.sessionType IN (com.example.fitlink.booking.model.SessionType.IN_PERSON,
                                   com.example.fitlink.booking.model.SessionType.INDIVIDUAL,
                                   com.example.fitlink.booking.model.SessionType.ONLINE,
                                   com.example.fitlink.booking.model.SessionType.ASSESSMENT_IN_PERSON,
                                   com.example.fitlink.booking.model.SessionType.ASSESSMENT_ONLINE)
            """)
    boolean existsByCoachIdAndClientIdAndSessionType(
            @Param("coachId")   Long coachId,
            @Param("clientId")  Long clientId,
            @Param("sessionType") com.example.fitlink.booking.model.SessionType sessionType);

    /** Rule: one session per day per coach per client. */
    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.client.id = :clientId
              AND b.coach.id  = :coachId
              AND CAST(b.scheduledStart AS date) = :slotDate
              AND b.status   <> 'CANCELLED'
            """)
    boolean existsByClientIdAndCoachIdOnDate(
            @Param("clientId") Long clientId,
            @Param("coachId")  Long coachId,
            @Param("slotDate") LocalDate slotDate);

    /** Assessment rule: only available if client has NO completed session with this coach. */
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
