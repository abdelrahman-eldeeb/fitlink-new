package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.AvailabilitySlot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface AvailabilitySlotRepository extends JpaRepository<AvailabilitySlot, Long> {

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

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END
            FROM AvailabilitySlot s
            WHERE s.coach.id   = :coachProfileId
              AND s.slotDate   = :slotDate
              AND s.startTime  = :startTime
            """)
    boolean existsByCoachIdAndSlotDateAndStartTime(
            @Param("coachProfileId") Long coachProfileId,
            @Param("slotDate")       LocalDate slotDate,
            @Param("startTime")      LocalTime startTime);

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
