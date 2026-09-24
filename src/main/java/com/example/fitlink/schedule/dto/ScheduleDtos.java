package com.example.fitlink.schedule.dto;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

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
            /** The column's CHECK (total_slots > 0) answered 0 with a 500. */
            @Positive(message = "A class needs at least 1 place.")
            int totalSlots,
            Long coachProfileId,
            /** A negative price was accepted and would have paid the client to attend. */
            @PositiveOrZero(message = "A class price can't be negative.")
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
            Boolean isActive,             // US-62a — false once the gym deactivates it
            String coachAssignmentStatus, // US-57d — "PENDING" | "ACCEPTED", null if unassigned
            String gymName,               // shown on the coach's own My Classes list
            Long gymId,                   // needed to link a browse card to its gym
            /** Whether the signed-in client has attended this class — then it is
             *  not offered to them again (owner, 2026-09-19; the server refuses
             *  the registration anyway). False for anyone who is not a client. */
            boolean attendedByMe,
            /** Its coach was suspended and the gym has not assigned another
             *  (phase_be). Only the gym and admin are ever sent one that is
             *  true — clients' lists leave it out. */
            boolean needsNewCoach
    ) {}

    /** paymentMethod is "VISA" | "CASH"; null means VISA. A CASH registration is
     *  held PENDING until the gym confirms the money arrived. */
    /** Null coachProfileId unassigns the class. */
    public record AssignClassCoachRequest(Long coachProfileId) {}

    public record RegisterForClassRequest(Long clientProfileId, String promoCode,
                                          String paymentMethod,
                                          /** Set to cover the place with a class-including
                                           *  membership instead of paying. */
                                          Long clientMembershipId) {}

    public record ClientClassRegistrationResponse(
            Long id,
            Long classScheduleId,
            String className,
            String classDate,
            String startTime,
            String endTime,
            String gymName,
            String status,
            /** US-57c — the coach who ran the class, so the client can see who
             *  their class rating also credits. Null for an unassigned class. */
            Long coachProfileId,
            String coachName,
            /** Needed to ask whether this client has a written review left for
             *  the gym before offering them the review box. */
            Long gymId,
            /** "PENDING" | "CONFIRMED" | "REJECTED". An unconfirmed cash place
             *  can't be rated, so the rating prompt waits for it to settle. */
            String paymentConfirmationStatus,
            /** UPCOMING | ACTIVE | ATTENDED | COMPLETED — the server's, like a
             *  booking's (BookingLifecycleStatus). Screens split on this. */
            String lifecycleStatus,
            java.time.LocalDateTime attendedAt
    ) {}

    /** Roster entry — who's registered for a gym's class, from the gym's side. */
    public record ClassRegistrantResponse(
            Long registrationId,
            Long clientProfileId,
            String clientFullName,
            /** Null once the place is cancelled. */
            String clientPhoneNumber,
            String status,
            /** Whether the caller's link to this client's profile will open. */
            Boolean clientProfileReachable,
            /** UPCOMING | ACTIVE | ATTENDED | COMPLETED — what "Mark as
             *  completed" is offered on (ATTENDED only). */
            String lifecycleStatus,
            java.time.LocalDateTime attendedAt,
            /** FITLINK | EXTERNAL (phase_bq). An EXTERNAL attendee was booked by
             *  the gym directly: clientProfileId is null, the name and phone are
             *  what the gym typed, and the place holds one spot and nothing else. */
            String bookingSource,
            /** FITLINK | EXTERNAL — the same as bookingSource, named for a roster. */
            String clientType
    ) {}

    /** A gym adding an attendee who booked with it directly, outside FitLink
     *  (phase_bq): a name and an Egyptian mobile number, nothing else. */
    public record ExternalAttendeeRequest(
            @jakarta.validation.constraints.NotBlank(message = "Enter the client's name.")
            @jakarta.validation.constraints.Size(max = 100, message = "The name is too long.")
            String clientName,
            @jakarta.validation.constraints.NotBlank(message = "Enter the client's phone number.")
            @jakarta.validation.constraints.Pattern(
                    regexp = com.example.fitlink.user.service.RegistrationValidator.PHONE_REGEX,
                    message = "Phone must be a valid Egyptian mobile number (e.g. 01012345678).")
            String clientPhone
    ) {}
}
