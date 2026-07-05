package com.example.fitlink.schedule.dto;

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
            Long coachProfileId
    ) {}

    public record ClassScheduleResponse(
            Long id,
            String className,
            LocalDate classDate,
            LocalTime startTime,
            LocalTime endTime,
            int totalSlots,
            int availableSlots
    ) {}

    public record RegisterForClassRequest(Long clientProfileId) {}

    /** Returned from GET /api/clients/{id}/class-registrations */
    public record ClientClassRegistrationResponse(
            Long id,
            Long classScheduleId,
            String className,
            String classDate,       // "YYYY-MM-DD"
            String startTime,       // "HH:mm"
            String endTime,         // "HH:mm"
            String gymName,
            String status           // REGISTERED | CANCELLED
    ) {}
}
