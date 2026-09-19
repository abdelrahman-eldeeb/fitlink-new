package com.example.fitlink.schedule.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/** Admin's "Classes cancelled for no coach" (phase_bl, ClassNoCoachRefundService). */
public final class NoCoachCancellationDtos {
    private NoCoachCancellationDtos() {}

    /** One class the job cancelled, with each place that has money on it. */
    public record CancelledClassResponse(
            Long classScheduleId,
            String className,
            LocalDate classDate,
            LocalTime startTime,
            LocalTime endTime,
            Long gymId,
            String gymName,
            LocalDateTime cancelledAt,
            /** Places admin can still refund, and what that would pay back. */
            int refundableCount,
            BigDecimal refundableTotal,
            List<ParticipantRefundResponse> participants
    ) {}

    /**
     * One place with money on it.
     *
     * <p>{@code status}: {@code HELD} — in admin credit, refundable here, for
     * {@code refundable}; {@code REFUNDED} — refunded from this queue at
     * {@code refundedAt}; {@code PAID_OUT} — the money already left admin
     * credit before the class was cancelled (sent, or cash handed to the gym),
     * so it is not this queue's to take back: a dispute is.
     */
    public record ParticipantRefundResponse(
            Long registrationId,
            Long paymentId,
            Long clientProfileId,
            String clientName,
            String paymentMethod,
            BigDecimal amountPaid,
            BigDecimal refundable,
            String status,
            LocalDateTime refundedAt
    ) {}

    /** What one Refund-all press refunded; zero of each when nothing was left. */
    public record RefundAllResponse(int refunded, BigDecimal total) {}
}
