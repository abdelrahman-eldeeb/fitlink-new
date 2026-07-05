package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.AvailabilitySlot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface AvailabilitySlotRepository extends JpaRepository<AvailabilitySlot, Long> {

    @Query("""
            SELECT s FROM AvailabilitySlot s
            WHERE s.coach.id      = :coachProfileId
              AND s.isBooked      = false
              AND s.slotDate      >= :fromDate
            ORDER BY s.slotDate ASC, s.startTime ASC
            """)
    List<AvailabilitySlot> findByCoachIdAndIsBookedFalseAndSlotDateGreaterThanEqualOrderBySlotDateAscStartTimeAsc(
            @Param("coachProfileId") Long coachProfileId,
            @Param("fromDate") LocalDate fromDate);

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END
            FROM AvailabilitySlot s
            WHERE s.coach.id   = :coachProfileId
              AND s.slotDate   = :slotDate
              AND s.startTime  = :startTime
            """)
    boolean existsByCoachIdAndSlotDateAndStartTime(
            @Param("coachProfileId") Long coachProfileId,
            @Param("slotDate") LocalDate slotDate,
            @Param("startTime") LocalTime startTime);

    /**
     * Frees a slot when a booking is cancelled. Uses native SQL so it works
     * regardless of whether Booking maps the slot as a @OneToOne entity or a
     * plain Long availability_slot_id column — both produce the same FK value
     * in the bookings table.
     */
    @Modifying
    @Query(value = "UPDATE availability_slots SET is_booked = false " +
                   "WHERE id = (SELECT availability_slot_id FROM bookings WHERE id = :bookingId)",
           nativeQuery = true)
    void unBookByBookingId(@Param("bookingId") Long bookingId);
}
