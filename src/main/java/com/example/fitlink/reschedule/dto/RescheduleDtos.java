package com.example.fitlink.reschedule.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public final class RescheduleDtos {
    private RescheduleDtos() {}

    public record ProposeRescheduleRequest(
            Long proposedSlotId,
            String requestedBy,       // "CLIENT" | "COACH"
            Long requesterProfileId
    ) {}

    public record RescheduleRequestResponse(
            Long id,
            Long bookingId,
            String requestedBy,
            String status,
            LocalDate proposedSlotDate,
            LocalTime proposedStartTime,
            LocalTime proposedEndTime,
            LocalDateTime createdAt,
            LocalDateTime respondedAt
    ) {}
}
