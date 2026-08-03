package com.example.fitlink.booking.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** See ARCHITECTURE.md for why DTOs are separate from entities and why
 *  they're nested records inside one class per domain. */
public final class BookingDtos {

    private BookingDtos() {
    }

    /** US-05a — coach manually opens a slot. */
    public record CreateAvailabilitySlotRequest(
            LocalDate slotDate,
            LocalTime startTime,
            LocalTime endTime
    ) {
    }

    public record AvailabilitySlotResponse(
            Long id,
            LocalDate slotDate,
            LocalTime startTime,
            LocalTime endTime,
            Boolean isBooked   // US-43a — included so a booked slot can offer "Join Waitlist" instead of "Book"
    ) {
    }

    /** US-05a — client books an open slot. */
    public record CreateBookingRequest(
            Long clientProfileId,
            Long availabilitySlotId,
            String sessionType, // "IN_PERSON" or "ONLINE"
            java.math.BigDecimal price,
            Long clientPackageId,    // US-16a — optional; pay via package credit instead of cash/card
            Long clientMembershipId, // optional; free in-person session covered by an active gym membership
            String promoCode,        // US-17 — optional
            Boolean useCredit,       // optional; pay via the client's My Credit balance instead
            Boolean randomCoach,     // client picked "Random" on a gym-generated slot; gym assigns/confirms after
            String paymentMethod     // "VISA" | "CASH"; package/membership/credit are inferred from the fields above
    ) {
    }

    public record BookingResponse(
            Long id,
            Long clientProfileId,
            String clientFullName,
            Long coachProfileId,
            String sessionType,
            String status,
            LocalDateTime scheduledStart,
            LocalDateTime scheduledEnd,
            java.math.BigDecimal price,
            String googleCalendarEventId,
            String completedBy,   // "COACH" | "SYSTEM" | null
            Long clientPackageId, // US-16a — null for a regular paid booking
            Boolean coachAssignmentPending,
            Long clientMembershipId // null unless this session was covered by a gym membership
    ) {
    }

    /** US-05b — backend calls Google Calendar then stores the resulting event id. */
    public record AttachCalendarEventRequest(
            String googleCalendarEventId
    ) {
    }

    /** "COACH" (manual) or "SYSTEM" (auto-completion timeout). */
    public record CompleteBookingRequest(String completedBy) {
    }

    /** Gym manually assigns a pending "Random" booking to a specific coach —
     *  requires that coach to have an open slot at the same date/time. */
    public record ReassignCoachRequest(Long coachProfileId) {
    }

    /** US-20 — a coach's private note about a client, one per booking. */
    public record SaveSessionNoteRequest(String noteText) {
    }

    public record SessionNoteResponse(
            Long id,
            Long bookingId,
            String noteText,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
    }
}
