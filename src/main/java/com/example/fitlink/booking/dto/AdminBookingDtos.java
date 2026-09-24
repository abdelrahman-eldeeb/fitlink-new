package com.example.fitlink.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Admin → Bookings: every booking with its whole lifecycle (owner decision 2026-09-23). */
public final class AdminBookingDtos {

    private AdminBookingDtos() {}

    /** One booking as the admin list shows it. */
    public record AdminBookingRow(
            Long id,
            Long clientProfileId,
            String clientName,
            Long coachProfileId,
            String coachName,
            Long gymId,
            String gymName,
            /** SESSION | PACKAGE | MEMBERSHIP — how the session was funded — or
             *  EXTERNAL: booked by the coach outside FitLink, never paid through it.
             *  CLASS for every class place, external or not (see bookingSource). */
            String kind,
            String sessionType,
            /** IN_PERSON | ONLINE */
            String deliveryMode,
            LocalDateTime scheduledStart,
            LocalDateTime scheduledEnd,
            /** UPCOMING | ACTIVE | ATTENDED | COMPLETED | CANCELLED | NO_SHOW */
            String lifecycleStatus,
            BigDecimal price,
            String paymentMethod,
            String paymentConfirmationStatus,
            LocalDateTime attendedAt,
            LocalDateTime completedAt,
            String completedBy,
            LocalDateTime cancelledAt,
            /** CLIENT | COACH | ADMIN | SYSTEM, or null for a cancellation from before this was recorded. */
            String cancelledBy,
            LocalDateTime noShowAt,
            LocalDateTime adminRefundedAt,
            BigDecimal adminRefundAmount,
            /** The lifecycle statuses an admin may set this booking to right now. */
            List<String> allowedTransitions,
            /** Whether the admin's manual Refund applies. */
            boolean refundable,
            /** FITLINK | EXTERNAL (phase_bq). */
            String bookingSource,
            /** FITLINK | EXTERNAL — the same as bookingSource, named for a roster. */
            String clientType,
            /** The phone the coach or gym typed for an external client; null for a
             *  FitLink client, whose number stays on their account. */
            String externalClientPhone
    ) {}

    public record AdminBookingPage(List<AdminBookingRow> items, int page, int size, boolean hasMore, long total,
                                   /** Per lifecycle status, under the same date and search filters. */
                                   java.util.Map<String, Long> counts) {}

    /** One admin change, for the detail view's history. */
    public record StatusChangeRow(String fromStatus, String toStatus, String actorName,
                                  String reason, LocalDateTime changedAt) {}

    /** The row, plus what the list leaves out. */
    public record AdminBookingDetail(
            AdminBookingRow booking,
            Long clientPackageId,
            Long clientMembershipId,
            /** Card/credit/cash payment row, if there is one. */
            Long paymentId,
            BigDecimal paymentAmount,
            /** COMPLETED | REFUNDED | … */
            String paymentStatus,
            /** HELD | RELEASED */
            String settlementStatus,
            /** What the payment still carries for the coach and gym — what a refund would return. */
            BigDecimal refundableAmount,
            /** QR: when and by whom the booking's code was scanned. */
            LocalDateTime scannedAt,
            String scannedByName,
            /** Strike impact: the client's no-show strikes, the coach's cancellation strikes. */
            int clientNoShowStrikes,
            int coachCancellationStrikes,
            List<StatusChangeRow> history
    ) {}

    /** Admin sets a booking's status. {@code reason} is optional and kept in the history. */
    public record SetStatusRequest(
            @NotBlank(message = "Choose the status to set.") String status,
            @Size(max = 500, message = "Keep the reason under 500 characters.") String reason
    ) {}

    public record RefundRequest(
            @Size(max = 500, message = "Keep the reason under 500 characters.") String reason) {}
}
