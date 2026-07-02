package com.example.fitlink.booking.repository;

import com.example.fitlink.booking.model.AvailabilitySlot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface AvailabilitySlotRepository extends JpaRepository<AvailabilitySlot, Long> {

    List<AvailabilitySlot> findByCoachIdAndIsBookedFalseAndSlotDateGreaterThanEqualOrderBySlotDateAscStartTimeAsc(
            Long coachProfileId, LocalDate fromDate);

    /** Used by WorkingHoursService to avoid creating duplicate slots. */
    boolean existsByCoachIdAndSlotDateAndStartTime(Long coachProfileId, LocalDate slotDate, LocalTime startTime);
}
