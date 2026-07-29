package com.example.fitlink.schedule.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public final class ScheduleDtos {
    private ScheduleDtos() {}

    public record CreateClassScheduleRequest(
            String className,
            LocalDate classDate,
            LocalTime startTime,
            LocalTime endTime,
            int totalSlots,
            Long coachProfileId,
            BigDecimal priceEgp           // ← new: set by gym at creation time
    ) {}

    public record ClassScheduleResponse(
            Long id,
            String className,
            LocalDate classDate,
            LocalTime startTime,
            LocalTime endTime,
            int totalSlots,
            int availableSlots,
            BigDecimal priceEgp,          // ← new: shown in client browse + bookings
            Long coachProfileId,
            String coachFullName,
            Boolean isActive              // US-62a — false once the gym deactivates it
    ) {}

    public record RegisterForClassRequest(Long clientProfileId, String promoCode) {}

    public record ClientClassRegistrationResponse(
            Long id,
            Long classScheduleId,
            String className,
            String classDate,
            String startTime,
            String endTime,
            String gymName,
            String status
    ) {}

    /** Roster entry — who's registered for a gym's class, from the gym's side. */
    public record ClassRegistrantResponse(
            Long registrationId,
            Long clientProfileId,
            String clientFullName,
            String clientPhoneNumber,
            String status
    ) {}
}
