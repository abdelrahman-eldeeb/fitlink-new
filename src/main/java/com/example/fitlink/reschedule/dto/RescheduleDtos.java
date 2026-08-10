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
            LocalDateTime respondedAt,
            /** "IN_PERSON" | "ONLINE" for the current booking and the proposal —
             *  moving between them changes the price. */
            String currentDeliveryMode,
            String proposedDeliveryMode,
            /**
             * What the client owes (positive) or is owed back (negative) if this
             * proposal is approved. Zero when the mode is unchanged.
             */
            java.math.BigDecimal priceDifference
    ) {}

    /** Approval body. paymentMethod is required only when priceDifference > 0. */
    public record ApproveRescheduleRequest(String paymentMethod) {}
}
