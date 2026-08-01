package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.model.SessionType;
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
     * Spring Data JPA automatically calls .name() on the SessionType enum
     * when passing it to a native SQL query, so the DB string comparison works.
     */
    @Query(value = "SELECT CASE WHEN COUNT(*) > 0 THEN TRUE ELSE FALSE END " +
            "FROM bookings " +
            "WHERE coach_profile_id = :coachId " +
            "  AND client_profile_id = :clientId " +
            "  AND session_type = :#{#sessionType.name()}",
            nativeQuery = true)
    boolean existsByCoachIdAndClientIdAndSessionType(
            @Param("coachId")      Long        coachId,
            @Param("clientId")     Long        clientId,
            @Param("sessionType")  SessionType sessionType);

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

    /** US-16a — how many CONFIRMED (not yet completed/cancelled) bookings are
     *  currently "reserving" a session credit from this package, used to
     *  block over-booking since the actual decrement only happens at
     *  completion time, not at booking time. */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            WHERE b.clientPackage.id = :clientPackageId
              AND b.status = 'CONFIRMED'
            """)
    long countConfirmedByClientPackageId(@Param("clientPackageId") Long clientPackageId);

    @Query("SELECT b FROM Booking b WHERE b.coach.affiliatedGym.id = :gymId "
            + "AND b.coachAssignmentPending = true ORDER BY b.scheduledStart")
    List<Booking> findPendingAssignmentByGymId(@Param("gymId") Long gymId);

    /** Auto-completion timeout: sessions still CONFIRMED well past their end time. */
    List<Booking> findByStatusAndScheduledEndBefore(BookingStatus status, LocalDateTime cutoff);

    /** Confirmed sessions starting inside the reminder window that haven't
     *  been reminded yet. The sent-marker is what makes this exactly-once. */
    @Query("""
            SELECT b FROM Booking b
            WHERE b.status = 'CONFIRMED'
              AND b.reminderSentAt IS NULL
              AND b.scheduledStart > :now
              AND b.scheduledStart <= :until
            """)
    List<Booking> findDueForReminder(@Param("now") LocalDateTime now,
                                     @Param("until") LocalDateTime until);

    /** US-29b — a coach's booking history within a reporting window. */
    @Query("SELECT b FROM Booking b WHERE b.coach.id = :coachId AND b.scheduledStart >= :since")
    List<Booking> findByCoachIdSince(@Param("coachId") Long coachId, @Param("since") LocalDateTime since);

    /** US-32a — platform-wide booking volume in a reporting window. */
    @Query("SELECT b FROM Booking b WHERE b.scheduledStart >= :since")
    List<Booking> findAllSince(@Param("since") LocalDateTime since);

    /** A client can't have a session and a class registered over the same
     *  time window, regardless of coach - used when registering for a class. */
    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.client.id       = :clientId
              AND b.status         <> 'CANCELLED'
              AND b.scheduledStart  < :end
              AND b.scheduledEnd    > :start
            """)
    boolean existsOverlappingForClient(
            @Param("clientId") Long clientId,
            @Param("start")    LocalDateTime start,
            @Param("end")      LocalDateTime end);
}