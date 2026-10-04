package com.example.fitlink.booking.dto;

import jakarta.validation.constraints.*;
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
            @NotNull(message = "Choose a date for the slot.") LocalDate slotDate,
            @NotNull(message = "Choose a start time.") LocalTime startTime,
            @NotNull(message = "Choose an end time.") LocalTime endTime,
            // Mirrors "a slot has to seat at least one client" in
            // AvailabilityServiceImpl. Null is still legal and still means 1.
            @Positive(message = "A slot must seat at least one client.") Integer maxClients,  // null = 1, the individual-session default
            /**
             * "IN_PERSON" | "ONLINE"; null defaults to IN_PERSON.
             *
             * A gym-affiliated coach may only add ONLINE slots — their in-person
             * schedule belongs to the gym, which generates it from working hours.
             */
            String deliveryMode
    ) {
    }

    /** Partial edit of an existing slot — any null field is left alone. */
    public record UpdateAvailabilitySlotRequest(
            LocalTime startTime,
            LocalTime endTime,
            Integer maxClients
    ) {
    }

    public record AvailabilitySlotResponse(
            Long id,
            LocalDate slotDate,
            LocalTime startTime,
            LocalTime endTime,
            Boolean isBooked,   // US-43a — no seats left, so offer "Join Waitlist" instead of "Book"
            Integer maxClients,
            Integer bookedCount,
            String deliveryMode
    ) {
    }

    /** US-05a — client books an open slot. */
    public record CreateBookingRequest(
            @NotNull(message = "A client profile is required.") Long clientProfileId,
            @NotNull(message = "Choose a time slot.") Long availabilitySlotId,
            @NotBlank(message = "Choose in person or online.") String sessionType, // "IN_PERSON" or "ONLINE"
            // Client-side ESTIMATE only. The server resolves the real price from
            // the slot's coach and delivery mode (SessionPricingResolver) and
            // charges that; if this is present and disagrees, the booking is
            // refused as stale. Never the figure anyone is charged — it used to
            // be, which let a client name their own price. See BookingServiceImpl.
            java.math.BigDecimal price,
            Long clientPackageId,    // US-16a — optional; pay via package credit instead of cash/card
            Long clientMembershipId, // optional; free in-person session covered by an active gym membership
            String promoCode,        // US-17 — optional
            Boolean useCredit,       // refused when true: My Credit is no longer a way to pay (phase_bu)
            Boolean randomCoach,     // client picked "Random" on a gym-generated slot; gym assigns/confirms after
            String paymentMethod     // "VISA" | "TOKENS"; package/membership are inferred from the fields above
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
            String completedBy,   // "COACH" | "ADMIN" | "SYSTEM" (before 2026-09-23) | null
            Long clientPackageId, // US-16a — null for a regular paid booking
            Boolean coachAssignmentPending,
            Long clientMembershipId, // null unless this session was covered by a gym membership
            /** The slot this booking sits in, so a coach can jump from a slot to
             *  the people in it. */
            Long availabilitySlotId,
            /** PENDING/CONFIRMED/REJECTED — an unconfirmed session can't be rated. */
            String paymentConfirmationStatus,
            /** "IN_PERSON" | "ONLINE", from the slot this booking sits in. */
            String deliveryMode,
            /** The coach's gym, when they have one — an in-person session with an
             *  affiliated coach happens on that gym's floor, so the client gets a
             *  way through to it. Null for an independent coach. */
            Long coachGymId,
            String coachGymName,
            /** The client's phone, for this booking's coach and the coach's gym
             *  only, while the booking is CONFIRMED or COMPLETED — gone once it
             *  is cancelled (owner, 2026-09-18). Null for everyone else. */
            String clientPhoneNumber,
            /** Whether the caller's link to this client's profile will open.
             *  An upcoming booking alone does not open it — only a completed
             *  session, a package or (for a gym) a membership or attended class
             *  does (OwnershipGuard.reachableClients). */
            Boolean clientProfileReachable,
            /** The coach's name, carried on the booking so a client's own
             *  history still names a coach whose profile is no longer found
             *  (suspended or unapproved — Discoverability). */
            String coachFullName,
            /** UPCOMING | ACTIVE | ATTENDED | COMPLETED — worked out on the
             *  server (BookingLifecycleStatus), so every screen shows the same
             *  thing. Screens split Upcoming / Completed on this, not on
             *  {@code status} and the device clock. CANCELLED and NO_SHOW appear
             *  only on the admin's booking screen. */
            String lifecycleStatus,
            /** When the QR was scanned; null until then. */
            LocalDateTime attendedAt,
            LocalDateTime completedAt,
            /** FITLINK | EXTERNAL (phase_bq). An EXTERNAL booking is someone the
             *  coach booked directly: clientProfileId is null, clientFullName and
             *  clientPhoneNumber are what the coach typed, and it holds one seat
             *  and nothing else. */
            String bookingSource,
            /** FITLINK | EXTERNAL — the same as bookingSource, named for a roster. */
            String clientType,
            /** The coach's photo, for the client's "Next session" card (owner,
             *  2026-10-03). Only an R2 file's URL — never the pre-R2 inline data
             *  URL, which would put a whole image in every booking row. Null when
             *  the coach has no uploaded photo. */
            String coachPhotoUrl,
            /** The coach's specialty names, for the same card. */
            java.util.List<String> coachSpecialtyNames
    ) {
    }

    /**
     * A coach booking someone into their own slot who booked with them directly,
     * outside FitLink (phase_bq). A name and a phone number are all there is —
     * no account, email, payment or package. The phone follows the rule every
     * FitLink sign-up uses.
     */
    public record CreateExternalBookingRequest(
            @NotNull(message = "Choose a time slot.") Long availabilitySlotId,
            @NotBlank(message = "Enter the client's name.")
            @jakarta.validation.constraints.Size(max = 100, message = "The name is too long.")
            String clientName,
            @NotBlank(message = "Enter the client's phone number.")
            @jakarta.validation.constraints.Pattern(
                    regexp = com.example.fitlink.user.service.RegistrationValidator.PHONE_REGEX,
                    message = "Phone must be a valid Egyptian mobile number (e.g. 01012345678).")
            String clientPhone
    ) {
    }

    /** Correcting an external booking's name or phone. Nothing else about it
     *  can change: it stays EXTERNAL, on the same seat, with no payment. */
    public record UpdateExternalBookingRequest(
            @NotBlank(message = "Enter the client's name.")
            @jakarta.validation.constraints.Size(max = 100, message = "The name is too long.")
            String clientName,
            @NotBlank(message = "Enter the client's phone number.")
            @jakarta.validation.constraints.Pattern(
                    regexp = com.example.fitlink.user.service.RegistrationValidator.PHONE_REGEX,
                    message = "Phone must be a valid Egyptian mobile number (e.g. 01012345678).")
            String clientPhone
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
