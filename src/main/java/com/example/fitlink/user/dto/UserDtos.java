package com.example.fitlink.user.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class UserDtos {
    private UserDtos() {}

    public record RegisterClientRequest(
            String googleId, String password, String email, String fullName,
            String phoneNumber, String profileImageUrl, LocalDate dateOfBirth, String gender
    ) {}

    public record RegisterCoachRequest(
            String googleId, String password, String email, String fullName,
            String phoneNumber, String profileImageUrl, LocalDate dateOfBirth, String gender,
            String bio, Integer experienceYears, String experienceDescription,
            String certificationPdf,
            Boolean isIndependent, Boolean offersOnline, String city,
            Long affiliatedGymId, String affiliatedGymName
    ) {}

    public record LoginRequest(String googleId) {}
    public record PasswordLoginRequest(String email, String password) {}
    public record CreateAdminRequest(String email, String password, String fullName) {}

    /** PATCH /api/admin/users/{userId}/status — ACTIVE or SUSPENDED. Reversible:
     *  an admin can flip a suspended account back to ACTIVE at any time. */
    public record SetUserStatusRequest(String status) {}

    public record UserResponse(
            Long id, String email, String fullName,
            String role, String status, LocalDate dateOfBirth
    ) {}

    /** Returned from GET /api/users/{id}/client-profile */
    public record ClientProfileResponse(
            Long id, Long userId, String gender, BigDecimal creditBalance,
            Long previousCoachId, String previousCoachName, String previousTrainerOther,
            Long trainsAtGymId, String trainsAtGymName, String trainsAtGymOther
    ) {}

    /** Returned from GET /api/clients/{clientProfileId} — read-only view for
     *  a coach/gym who has an existing relationship with this client (e.g.
     *  via a booking), looked up by clientProfileId rather than userId.
     *  Deliberately excludes creditBalance - that's private to the client. */
    public record ClientDetailResponse(
            Long id, String fullName, String gender, LocalDate dateOfBirth, String phoneNumber,
            String previousCoachName, String previousTrainerOther,
            String trainsAtGymName, String trainsAtGymOther
    ) {}

    /** PATCH /api/users/{id}/profile — any role can update their DOB */
    public record UpdateBasicProfileRequest(LocalDate dateOfBirth) {}

    /** PATCH /api/users/{id}/client-profile — client-specific fields.
     *  previousCoachId/trainsAtGymId pick an existing coach/gym on FitLink;
     *  the matching *Other field is the free-text fallback when the
     *  trainer/gym isn't on the app. Callers should send whichever pair
     *  applies and leave the other pair null. */
    public record UpdateClientProfileRequest(
            String gender,
            Long previousCoachId, String previousTrainerOther,
            Long trainsAtGymId, String trainsAtGymOther
    ) {}

    /** PUT /api/coaches/{id}/profile — coach-editable fields that are shown on
     *  the client-facing coach profile but had no edit surface until now. */
    public record UpdateCoachProfileRequest(
            String bio,
            Integer experienceYears,
            String experienceDescription,
            String city
    ) {}

    public record CoachProfileResponse(
            Long   id,
            Long   userId,
            String fullName,
            String bio,
            Integer experienceYears,
            String  experienceDescription,
            Boolean isIndependent,
            Boolean offersOnline,
            String  city,
            String  approvalStatus,
            String  pendingRejectionReason,
            List<String> specialtyNames,
            BigDecimal gymRevenueSharePercentage,
            String  certificationPdfStatus,
            String  certificationPdfRejection,
            LocalDate dateOfBirth,          // from User — shown on client-facing profile
            String  affiliatedGymDisplay,   // gym name (platform or "Other"), null if independent
            String  phoneNumber,
            BigDecimal averageRating,       // US-13a/US-14 — null until first rating
            Integer ratingCount,
            Boolean isVerifiedTopCoach,
            Long    affiliatedGymId         // null unless affiliated with a platform gym (not free-text "Other")
    ) {}

    public record UpdateCoachSpecialtiesRequest(List<Long> specialtyIds) {}
    public record RejectRequest(String reason) {}
    public record SetGymRevenueShareRequest(BigDecimal percentage) {}
}
