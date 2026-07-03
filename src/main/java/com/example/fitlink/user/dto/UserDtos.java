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
    /** US-01a — client self-registers, active immediately. password is
     *  mandatory (min 8 chars, validated in AuthServiceImpl); googleId is
     *  optional metadata that enables the "Continue with Google" quick
     *  login path on top of the password that's always set. */
    public record RegisterClientRequest(
            String googleId,
            String password,
            String email,
            String fullName,
            String phoneNumber,
            String profileImageUrl,
            java.time.LocalDate dateOfBirth,  // mandatory, must be 16+
            String gender                      // 'male' or 'female'
    ) {
    }

    /** US-01b — coach registers with experience and optional certification PDF. */
    public record RegisterCoachRequest(
            String googleId,
            String password,
            String email,
            String fullName,
            String phoneNumber,
            String profileImageUrl,
            java.time.LocalDate dateOfBirth,
            String gender,
            String bio,
            Integer experienceYears,
            String experienceDescription,
            String certificationPdf,   // base64-encoded PDF, optional
            Boolean isIndependent,
            Boolean offersOnline,
            String city
    ) {
    }

    /** Returning-user sign-in via Google - same googleId for any role. */
    public record LoginRequest(
            String googleId
    ) {
    }

    /** Returning-user sign-in via email + password. */
    public record PasswordLoginRequest(
            String email,
            String password
    ) {
    }

    /** Admin-only - creates another admin account directly, skipping the
     *  normal registration/approval flow. */
    public record CreateAdminRequest(
            String email,
            String password,
            String fullName,
            String phoneNumber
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
            Integer experienceYears,
            String experienceDescription,
            Boolean isIndependent,
            Boolean offersOnline,
            String city,
            String approvalStatus,
            String pendingRejectionReason,
            List<String> specialtyNames,
            java.math.BigDecimal gymRevenueSharePercentage,
            /** null if no cert was uploaded; otherwise PENDING/APPROVED/REJECTED */
            String certificationPdfStatus,
            String certificationPdfRejection
    ) {
    }
}
