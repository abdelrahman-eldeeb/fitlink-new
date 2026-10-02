package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.AvailabilitySlot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.fitlink.workinghours.model.DeliveryMode;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AvailabilitySlotRepository extends JpaRepository<AvailabilitySlot, Long> {

    /**
     * The slot, with its row locked for the rest of the transaction.
     *
     * <p>Capacity is a counted answer, not a stored one: {@code SlotCapacityService}
     * counts live bookings and pending reschedule proposals and compares the
     * total against {@code max_clients}. Counting and then inserting is a
     * read-then-write, and unlike a client double-booking — which
     * {@code uq_bookings_slot_client} refuses outright — <em>nothing in the
     * schema can express "at most N rows"</em>. Two clients arriving together
     * for the last seat both counted zero and both got it. An integration test
     * against a real Postgres caught exactly that: two bookings on a
     * one-seat slot.
     *
     * <p>So the seat is claimed under a row lock instead. Whoever holds this
     * lock is the only one counting, and the loser recounts after the winner
     * has committed — which is when the seat is visibly gone.
     *
     * <p>Take it <b>before</b> the capacity check and hold it to commit. Taking
     * it afterwards locks a row whose answer is already stale.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM AvailabilitySlot s WHERE s.id = :id")
    Optional<AvailabilitySlot> findByIdForUpdate(@Param("id") Long id);

    /**
     * Returns open slots that haven't started yet:
     * - Any future date, OR
     * - Today but startTime >= currentTime (slot disappears the moment it starts).
     *
     * Example: at 22:01 the 22:00 slot is gone; at exactly 22:00 it still shows.
     */
    @Query("""
            SELECT s FROM AvailabilitySlot s
            WHERE s.coach.id  = :coachProfileId
              AND s.isBooked  = false
              AND (
                s.slotDate > :today
                OR (s.slotDate = :today AND s.startTime >= :currentTime)
              )
            ORDER BY s.slotDate ASC, s.startTime ASC
            """)
    List<AvailabilitySlot> findUpcomingOpenSlots(
            @Param("coachProfileId") Long coachProfileId,
            @Param("today")          LocalDate today,
            @Param("currentTime")    LocalTime currentTime);

    /** Of these coaches, the ones with an open slot still to start on `day` —
     *  Explore's "Available today". Same open/not-started rule as
     *  findUpcomingOpenSlots, one query for the whole list. */
    @Query("""
            SELECT DISTINCT s.coach.id FROM AvailabilitySlot s
            WHERE s.coach.id IN :coachProfileIds
              AND s.isBooked = false
              AND s.slotDate = :day
              AND s.startTime >= :currentTime
            """)
    List<Long> findCoachIdsWithOpenSlotOn(
            @Param("coachProfileIds") Collection<Long> coachProfileIds,
            @Param("day")             LocalDate day,
            @Param("currentTime")     LocalTime currentTime);

    /** US-43a — same window as findUpcomingOpenSlots but includes booked
     *  slots too, so a client can see a taken slot and join its waitlist. */
    @Query("""
            SELECT s FROM AvailabilitySlot s
            WHERE s.coach.id  = :coachProfileId
              AND (
                s.slotDate > :today
                OR (s.slotDate = :today AND s.startTime >= :currentTime)
              )
            ORDER BY s.slotDate ASC, s.startTime ASC
            """)
    List<AvailabilitySlot> findUpcomingSlots(
            @Param("coachProfileId") Long coachProfileId,
            @Param("today")          LocalDate today,
            @Param("currentTime")    LocalTime currentTime);

    /**
     * Whether this coach already has a slot of this kind at this time.
     *
     * Scoped by delivery mode: in-person and online run as independent
     * schedules and are allowed to overlap, so 09:00 in person and 09:00 online
     * are two different slots rather than a duplicate.
     */
    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END
            FROM AvailabilitySlot s
            WHERE s.coach.id      = :coachProfileId
              AND s.slotDate      = :slotDate
              AND s.startTime     = :startTime
              AND s.deliveryMode  = :deliveryMode
            """)
    boolean existsByCoachIdAndSlotDateAndStartTimeAndMode(
            @Param("coachProfileId") Long coachProfileId,
            @Param("slotDate")       LocalDate slotDate,
            @Param("startTime")      LocalTime startTime,
            @Param("deliveryMode")   DeliveryMode deliveryMode);

    @Modifying
    @Query(value = "UPDATE availability_slots SET is_booked = false " +
                   "WHERE id = (SELECT availability_slot_id FROM bookings WHERE id = :bookingId)",
           nativeQuery = true)
    void unBookByBookingId(@Param("bookingId") Long bookingId);

    /** Gym coach reassignment — is there an open, never-touched slot for this
     *  coach at the exact time a pending booking already reserved? */
    @Query("""
            SELECT s FROM AvailabilitySlot s
            WHERE s.coach.id   = :coachProfileId
              AND s.slotDate   = :slotDate
              AND s.startTime  = :startTime
              AND s.endTime    = :endTime
              AND s.isBooked   = false
            """)
    Optional<AvailabilitySlot> findOpenSlotForReassignment(
            @Param("coachProfileId") Long coachProfileId,
            @Param("slotDate")       LocalDate slotDate,
            @Param("startTime")      LocalTime startTime,
            @Param("endTime")        LocalTime endTime);
}
