package com.example.fitlink.schedule.dto;

import java.time.LocalDate;
import java.time.LocalTime;

/** See ARCHITECTURE.md for why DTOs are separate from entities and why
 *  they're nested records inside one class per domain. */
public final class ScheduleDtos {

    private ScheduleDtos() {
    }

    /** US-08 — gym defines a class with a fixed slot capacity. */
    public record CreateClassScheduleRequest(
            String className,
            LocalDate classDate,
            LocalTime startTime,
            LocalTime endTime,
            Integer totalSlots,
            Long coachProfileId // nullable — unstaffed/self-led class
    ) {
    }

    public record ClassScheduleResponse(
            Long id,
            String className,
            LocalDate classDate,
            LocalTime startTime,
            LocalTime endTime,
            Integer totalSlots,
            Integer availableSlots
    ) {
    }

    /** US-08 — client registers, decrementing availableSlots. */
    public record RegisterForClassRequest(
            Long clientProfileId
    ) {
    }
}
