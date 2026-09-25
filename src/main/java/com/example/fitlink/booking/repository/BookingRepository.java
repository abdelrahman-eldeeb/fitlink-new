package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.model.SessionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface BookingRepository extends JpaRepository<Booking, Long>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<Booking> {

    /** Held to commit by every status change, so two taps of one button, a
     *  scan and a completion, or an admin and a coach, apply one at a time and
     *  the second sees what the first wrote. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.id = :id")
    java.util.Optional<Booking> findByIdForUpdate(@Param("id") Long id);

    /** A client's own list: live and completed only. CANCELLED and NO_SHOW are
     *  the admin's to see (owner decision 2026-09-23). */
    @Query("""
            SELECT b FROM Booking b WHERE b.client.id = :clientId
              AND b.status IN (com.example.fitlink.booking.model.BookingStatus.CONFIRMED,
                               com.example.fitlink.booking.model.BookingStatus.COMPLETED)
            ORDER BY b.scheduledStart DESC
            """)
    List<Booking> findVisibleByClientId(@Param("clientId") Long clientId,
            org.springframework.data.domain.Pageable pageable);

    /** The same for a coach's list, which is also what the coach's gym reads. */
    @Query("""
            SELECT b FROM Booking b WHERE b.coach.id = :coachId
              AND b.status IN (com.example.fitlink.booking.model.BookingStatus.CONFIRMED,
                               com.example.fitlink.booking.model.BookingStatus.COMPLETED)
            ORDER BY b.scheduledStart DESC
            """)
    List<Booking> findVisibleByCoachId(@Param("coachId") Long coachId,
            org.springframework.data.domain.Pageable pageable);


    @Query("SELECT b FROM Booking b WHERE b.client.id = :clientId ORDER BY b.scheduledStart DESC")
    List<Booking> findByClientIdOrderByScheduledStartDesc(@Param("clientId") Long clientId);

    /** The same, bounded — a booking history grows for the life of the
     *  account. See PageParams (§0.2a 11). */
    @Query("SELECT b FROM Booking b WHERE b.client.id = :clientId ORDER BY b.scheduledStart DESC")
    List<Booking> findByClientIdOrderByScheduledStartDesc(@Param("clientId") Long clientId,
            org.springframework.data.domain.Pageable pageable);

    /** A coach's FitLink bookings — clients, money, suspension. External
     *  bookings are the coach's own arrangements and are left out (phase_bq). */
    @Query("SELECT b FROM Booking b WHERE b.coach.id = :coachId"
            + " AND b.bookingSource = com.example.fitlink.booking.model.BookingSource.FITLINK"
            + " ORDER BY b.scheduledStart DESC")
    List<Booking> findByCoachIdOrderByScheduledStartDesc(@Param("coachId") Long coachId);

    /** The same, bounded — a booking history grows for the life of the
     *  account. See PageParams (§0.2a 11). */
    @Query("SELECT b FROM Booking b WHERE b.coach.id = :coachId ORDER BY b.scheduledStart DESC")
    List<Booking> findByCoachIdOrderByScheduledStartDesc(@Param("coachId") Long coachId,
            org.springframework.data.domain.Pageable pageable);

    /** Seats a slot has given out. A cancelled booking gives its seat back,
     *  which is why it is excluded rather than counted. FitLink and external
     *  bookings alike — a seat is a seat (phase_bq). */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            WHERE b.availabilitySlot.id = :slotId
              AND b.status <> 'CANCELLED'
            """)
    int countLiveBySlotId(@Param("slotId") Long slotId);

    /** Batch form of countLiveBySlotId, so listing a month of slots is one
     *  query rather than one per slot. Slots with no bookings are absent. */
    @Query("""
            SELECT b.availabilitySlot.id, COUNT(b) FROM Booking b
            WHERE b.availabilitySlot.id IN :slotIds
              AND b.status <> 'CANCELLED'
            GROUP BY b.availabilitySlot.id
            """)
    List<Object[]> countLiveBySlotIds(@Param("slotIds") Collection<Long> slotIds);

    /** Every booking a slot has ever had, cancelled ones included — a late
     *  cancel's kept half hangs off a cancelled one (LateCancellationFees). */
    List<Booking> findByAvailabilitySlotId(Long availabilitySlotId);

    /** How many other bookings on the slot are still on (CONFIRMED,
     *  COMPLETED, or a NO_SHOW that kept its seat) — zero means the one being cancelled is the last
     *  (LateCancellationFees.onCoachCancellation). A query, so it reads the
     *  rows as committed rather than whatever this transaction has loaded. */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            WHERE b.availabilitySlot.id = :slotId AND b.id <> :exceptBookingId
              AND b.status IN (com.example.fitlink.booking.model.BookingStatus.CONFIRMED,
                               com.example.fitlink.booking.model.BookingStatus.COMPLETED,
                               com.example.fitlink.booking.model.BookingStatus.NO_SHOW)
            """)
    long countStillOnSlotExcept(@Param("slotId") Long slotId, @Param("exceptBookingId") Long exceptBookingId);

    /** Guards the same client taking two seats on one group slot. */
    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.availabilitySlot.id = :slotId
              AND b.client.id           = :clientId
              AND b.status             <> 'CANCELLED'
            """)
    boolean existsLiveBySlotIdAndClientId(@Param("slotId") Long slotId,
                                          @Param("clientId") Long clientId);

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

    /** US-16a — how many CONFIRMED bookings are still "reserving" a session
     *  credit from this package, used to block over-booking.
     *
     *  <p>A session comes off a package when a scanned session is completed
     *  (phase_bs, owner brief 2026-09-25), so a live booking — scanned or not —
     *  still holds its session until then. One that already took its session
     *  (an admin reopened a completed booking) holds nothing more. Pending
     *  walk-in visits reserve too: ClientPackageService.reservedSessions. */
    @Query("""
            SELECT COUNT(b) FROM Booking b
            WHERE b.clientPackage.id = :clientPackageId
              AND b.status = 'CONFIRMED'
              AND b.packageSessionUsedAt IS NULL
            """)
    long countConfirmedByClientPackageId(@Param("clientPackageId") Long clientPackageId);

    /** A package's booked sessions, for its usage history. */
    List<Booking> findByClientPackageIdOrderByScheduledStartDesc(Long clientPackageId);

    /** Stamps that this booking took its package session. One caller wins: a
     *  second completion finds it set and takes nothing (phase_bs). */
    @Modifying
    @Query("UPDATE Booking b SET b.packageSessionUsedAt = :now WHERE b.id = :id AND b.packageSessionUsedAt IS NULL")
    int claimPackageSession(@Param("id") Long bookingId, @Param("now") java.time.LocalDateTime now);

    /** Undoes {@link #claimPackageSession}; 1 only if a session was taken. */
    @Modifying
    @Query("UPDATE Booking b SET b.packageSessionUsedAt = NULL WHERE b.id = :id AND b.packageSessionUsedAt IS NOT NULL")
    int releasePackageSession(@Param("id") Long bookingId);

    @Query("SELECT b FROM Booking b WHERE b.coach.affiliatedGym.id = :gymId "
            + "AND b.coachAssignmentPending = true ORDER BY b.scheduledStart")
    List<Booking> findPendingAssignmentByGymId(@Param("gymId") Long gymId);

    /** Confirmed sessions starting inside the reminder window that haven't
     *  been reminded yet. The sent-marker is what makes this exactly-once.
     *  FitLink clients only: an external one has no account to remind. */
    @Query("""
            SELECT b FROM Booking b
            WHERE b.status = 'CONFIRMED'
              AND b.bookingSource = com.example.fitlink.booking.model.BookingSource.FITLINK
              AND b.reminderSentAt IS NULL
              AND b.scheduledStart > :now
              AND b.scheduledStart <= :until
            """)
    List<Booking> findDueForReminder(@Param("now") LocalDateTime now,
                                     @Param("until") LocalDateTime until);

    /** US-29b — a coach's FitLink booking history within a reporting window. */
    @Query("SELECT b FROM Booking b WHERE b.coach.id = :coachId AND b.scheduledStart >= :since"
            + " AND b.bookingSource = com.example.fitlink.booking.model.BookingSource.FITLINK")
    List<Booking> findByCoachIdSince(@Param("coachId") Long coachId, @Param("since") LocalDateTime since);

    /** US-32a — platform-wide booking volume in a reporting window. FitLink
     *  bookings only: an external one was never the platform's. */
    @Query("SELECT b FROM Booking b WHERE b.scheduledStart >= :since"
            + " AND b.bookingSource = com.example.fitlink.booking.model.BookingSource.FITLINK")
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

    /** Cash sessions with this coach awaiting their confirmation of receipt.
     *
     *  <p>Live bookings only, here and in the two below. A cancelled or
     *  no-show booking keeps its PENDING flag — no cancel path clears it — and
     *  the auto-confirm sweep used to confirm those too, an hour after the
     *  session would have ended: a payment recorded and the coach credited for
     *  cash that never changed hands. */
    @Query("SELECT b FROM Booking b WHERE b.availabilitySlot.coach.id = :coachId "
            + "AND b.status IN (com.example.fitlink.booking.model.BookingStatus.CONFIRMED, com.example.fitlink.booking.model.BookingStatus.COMPLETED) "
            + "AND b.paymentConfirmationStatus = 'PENDING' ORDER BY b.availabilitySlot.slotDate, b.availabilitySlot.startTime")
    List<Booking> findPendingPaymentByCoachId(@Param("coachId") Long coachId);

    /** Same, for every coach at a gym — the gym settles cash for its own coaches. */
    @Query("SELECT b FROM Booking b WHERE b.availabilitySlot.coach.affiliatedGym.id = :gymId "
            + "AND b.status IN (com.example.fitlink.booking.model.BookingStatus.CONFIRMED, com.example.fitlink.booking.model.BookingStatus.COMPLETED) "
            + "AND b.paymentConfirmationStatus = 'PENDING' ORDER BY b.availabilitySlot.slotDate, b.availabilitySlot.startTime")
    List<Booking> findPendingPaymentByGymId(@Param("gymId") Long gymId);

    /** Every cash session still awaiting a decision, for the auto-confirm sweep. */
    @Query("SELECT b FROM Booking b WHERE b.paymentConfirmationStatus = 'PENDING' "
            + "AND b.status IN (com.example.fitlink.booking.model.BookingStatus.CONFIRMED, com.example.fitlink.booking.model.BookingStatus.COMPLETED)")
    List<Booking> findAllPendingPayment();

    /** A session bought with this package that still lies ahead, or has happened
     *  but hasn't been finalised. Used to tell "last session booked" apart from
     *  "last session actually done". */
    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.clientPackage.id = :clientPackageId
              AND b.status = 'CONFIRMED'
              AND b.scheduledEnd > :now
            """)
    boolean existsUnfinishedForClientPackage(@Param("clientPackageId") Long clientPackageId,
                                             @Param("now") LocalDateTime now);

    /** Live bookings a package or membership covers — ended with it when it is
     *  refunded in full (RefundClosureService). */
    List<Booking> findByClientPackage_IdAndStatus(Long clientPackageId, BookingStatus status);

    List<Booking> findByClientMembership_IdAndStatus(Long clientMembershipId, BookingStatus status);
}
