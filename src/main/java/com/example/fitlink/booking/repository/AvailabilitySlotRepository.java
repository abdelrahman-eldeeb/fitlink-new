package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.AvailabilitySlot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface AvailabilitySlotRepository extends JpaRepository<AvailabilitySlot, Long> {

    // Bug fix: same pattern - coach is a @ManyToOne entity, not a plain coachId
    // field, so Spring Data cannot derive these queries from the method name.
    // Explicit JPQL traverses the association correctly.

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
}
