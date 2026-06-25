package com.example.fitlink.user.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Request/response shapes for the user domain - the JSON contracts the
 * frontend actually talks to, kept separate from the User/ClientProfile/
 * CoachProfile entities (see ARCHITECTURE.md "Why entities live in model/").
 *
 * Records nested inside one class purely to avoid a dozen tiny one-record
 * files per domain; the private constructor just blocks anyone from
 * accidentally instantiating UserDtos itself (it only exists as a namespace).
 */
public final class UserDtos {

    private UserDtos() {
    }

    /** US-01a — client self-registers via Google, active immediately. */
    public record RegisterClientRequest(
            String googleId,
            String email,
            String fullName,
            String phoneNumber,
            String profileImageUrl
    ) {
    }

    /** US-01b — coach registers via Google, lands in PENDING approval. */
    public record RegisterCoachRequest(
            String googleId,
            String email,
            String fullName,
            String phoneNumber,
            String profileImageUrl,
            String bio,
            Boolean isIndependent,
            Boolean offersOnline,
            String city
    ) {
    }

    /** US-02 — applies to any role, not just clients (e.g. coach/gym manager too). */
    public record UpdateBasicProfileRequest(
            LocalDate dateOfBirth
    ) {
    }

    /** US-02 — client-specific field only. */
    public record UpdateClientProfileRequest(
            String gender
    ) {
    }

    public record UserResponse(
            Long id,
            String email,
            String fullName,
            String role,
            String status,
            LocalDate dateOfBirth
    ) {
    }

    /** Closes a real gap: nothing previously returned a client's own
     *  clientProfileId - registration only ever returned the User.id, but
     *  every booking/payment/workout/health endpoint requires
     *  clientProfileId, not userId. */
    public record ClientProfileResponse(
            Long id,
            Long userId,
            String gender
    ) {
    }

    /** US-03a — coach sets which specialties they offer, so client search
     *  by specialtyId has something to actually match against. Replaces the
     *  full set each call (not additive) - simpler semantics than separate
     *  add/remove endpoints for a small list like this. */
    public record UpdateCoachSpecialtiesRequest(
            List<Long> specialtyIds
    ) {
    }

    public record CoachProfileResponse(
            Long id,
            Long userId,
            String fullName,
            String bio,
            Boolean isIndependent,
            Boolean offersOnline,
            String city,
            String approvalStatus,
            List<String> specialtyNames,
            java.math.BigDecimal gymRevenueSharePercentage
    ) {
    }
}
