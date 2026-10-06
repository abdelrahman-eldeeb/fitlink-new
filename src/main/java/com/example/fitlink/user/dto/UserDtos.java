package com.example.fitlink.user.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class UserDtos {
    private UserDtos() {}

    /**
     * `googleIdToken` is the Google ID token carried over from a
     * REGISTRATION_REQUIRED sign-in. When present it is re-verified
     * server-side and becomes the account's Google link, and `password`
     * may then be omitted.
     *
     * The old unverified `googleId` field is gone: it was a value the
     * client made up (`dev-<uuid>` from localStorage), and the account's
     * Google id now only ever comes from a verified token.
     */
    public record RegisterClientRequest(
            String googleIdToken,
            String password, String email, String fullName,
            String phoneNumber, String profileImageUrl, LocalDate dateOfBirth, String gender,
            List<Long> fitnessGoalSpecialtyIds,
            String referralCode          // US-47a/US-47b — another client's shareable code, optional
    ) {}

    /** See RegisterClientRequest for how googleIdToken is used. */
    public record RegisterCoachRequest(
            String googleIdToken,
            String password, String email, String fullName,
            String phoneNumber, String profileImageUrl, LocalDate dateOfBirth, String gender,
            String bio,
            /**
             * Where the coach has trained, and for how long. Required at signup:
             * experienceYears is derived from these, so there is no raw number to
             * send. At least one entry must be present.
             */
            List<TrainingHistoryEntry> trainingHistory,
            String experienceDescription,
            /** Required at signup — a coach is not reviewable without one. */
            String certificationPdf,
            /**
             * Optional second document, reviewed separately. Approved, it lets
             * the coach sell packages that include a diet plan and write those
             * plans; skipped here, it can be uploaded from the profile later.
             * Either way it never blocks the coach's own approval.
             */
            String nutritionCertificationPdf,
            /**
             * Required (non-null): false means the coach declared independence,
             * which is a valid answer. Null means the question was never answered
             * and is rejected.
             */
            Boolean isIndependent, Boolean offersOnline, String city,
            Long affiliatedGymId, String affiliatedGymName,
            /**
             * Required at signup — at least one. Specialties are what search,
             * recommendations and a client's fitness-goal matching all rank on,
             * so a coach with none is invisible to the feature that is supposed
             * to find them.
             */
            List<Long> specialtyIds,
            /** Optional pin for where the coach trains (phase_by) — the same
             *  fixed location the profile's picker sets later. Both or neither. */
            Double latitude,
            Double longitude,
            /** Required: the Egyptian national ID, 14 digits (Arabic-Indic digits,
             *  spaces and dashes accepted and folded). Stored encrypted; see
             *  CoachProfile#nationalIdEncrypted. Last so the record's order
             *  stays compatible. experienceDescription above is no longer sent
             *  by the sign-up form (2026-10-05) but is still accepted: it is the
             *  profile's "Experience" text, edited there. */
            String nationalId
    ) {}

    public record PasswordLoginRequest(String email, String password) {}
    public record CreateAdminRequest(String email, String password, String fullName) {}

    /** PATCH /api/admin/users/{userId}/status — ACTIVE or SUSPENDED. Reversible:
     *  an admin can flip a suspended account back to ACTIVE at any time. */
    public record SetUserStatusRequest(String status) {}

    /** PATCH /api/admin/users/{userId}/suspend — US-35a. durationDays null means
     *  permanent; a number means the suspension auto-lifts after that many days. */
    public record SuspendUserRequest(String reason, Integer durationDays) {}

    public record UserResponse(
            Long id, String email, String fullName,
            String role, String status, LocalDate dateOfBirth,
            String suspensionReason, String suspendedUntil, Boolean autoSuspended
    ) {}

    /** Returned from GET /api/users/{id}/client-profile */
    public record ClientProfileResponse(
            Long id, Long userId, String gender, BigDecimal creditBalance,
            Boolean blockCoachInquiries,
            List<Long> fitnessGoalSpecialtyIds,
            List<String> fitnessGoalNames,
            String city,
            /** Every trainer/gym the client named. Supersedes the singular
             *  fields above, which are kept only for older clients. */
            List<TrainingBackgroundEntry> previousTrainers,
            List<TrainingBackgroundEntry> trainingGyms,
            /** phase_cc — the picked FitLink avatar, null until one is picked. */
            String avatarKey
    ) {}

    /** Returned from GET /api/clients/{clientProfileId} and GET
     *  /api/clients/search — read-only view for a coach/gym looking up or
     *  browsing a client, looked up by clientProfileId rather than userId.
     *  Deliberately excludes creditBalance - that's private to the client. */
    public record ClientDetailResponse(
            Long id, String fullName, String gender, LocalDate dateOfBirth, String phoneNumber,
            /** Training Background, shown under About on the coach's view. */
            List<TrainingBackgroundEntry> previousTrainers,
            List<TrainingBackgroundEntry> trainingGyms,
            /** GET /api/clients/{id} only: the caller may read this record but
             *  not write to it (ClientContact.readOnly) — a coach whose tie is
             *  a class they teach, or a prospect. Null on directory rows. */
            Boolean readOnly
    ) {}

    /** PATCH /api/users/{id}/profile — any role can update their DOB */
    public record UpdateBasicProfileRequest(LocalDate dateOfBirth) {}

    /** PATCH /api/users/{id}/client-profile — client-specific fields.
     *  Training background lives in previousTrainers/trainingGyms below; the
     *  old singular previousCoachId/trainsAtGymId pairs were dropped in phase O. */
    public record UpdateClientProfileRequest(
            String gender,
            /** Null leaves the client's current setting untouched. */
            Boolean blockCoachInquiries,
            String city,
            /** Replace-all: whatever is sent becomes the client's full list.
             *  Null leaves the existing entries untouched, so a caller that
             *  doesn't know about these fields can't wipe them. */
            List<TrainingBackgroundEntry> previousTrainers,
            List<TrainingBackgroundEntry> trainingGyms,
            /** phase_cc — key of a FitLink avatar. Null leaves it untouched. */
            @jakarta.validation.constraints.Pattern(regexp = "[a-z0-9-]{1,32}",
                    message = "Avatar must be one of the FitLink avatars")
            String avatarKey
    ) {}

    /** PUT /api/coaches/{id}/profile — coach-editable fields that are shown on
     *  the client-facing coach profile but had no edit surface until now. */
    public record UpdateCoachProfileRequest(
            String bio,
            String photoImage,
            /**
             * Replace-all. Null leaves the existing history untouched, which is
             * what the photo-only upload path relies on.
             *
             * experienceYears is deliberately absent: it is computed from these
             * entries, so accepting a number here would let the two disagree.
             */
            List<TrainingHistoryEntry> trainingHistory,
            String experienceDescription,
            String city,
            Boolean blockJobOffers,
            Integer minNoticeHours
    ) {}

    public record CoachProfileResponse(
            Long   id,
            Long   userId,
            String fullName,
            String bio,
            String photoImage,
            /** Derived from trainingHistory — never set directly. */
            Integer experienceYears,
            List<TrainingHistoryEntry> trainingHistory,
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
            Long    affiliatedGymId,        // null unless affiliated with a platform gym (not free-text "Other")
            Boolean blockJobOffers,
            Integer minNoticeHours,         // US-44 — null means no minimum notice required
            /** The coach's gym is suspended, so their in-person slots and
             *  packages can't be booked or bought; online still can (owner
             *  decision 2026-09-19). False for an independent coach. */
            boolean inPersonPaused,
            /** Where clients find this coach — their own pin, or, for a
             *  gym-employed coach who has not set one, their gym's. Fixed:
             *  changed only by the coach (PUT /api/coaches/{id}/location) or,
             *  for the fallback, by the gym. Null when neither exists. */
            Double latitude,
            Double longitude,
            /** True when latitude/longitude are the employing gym's, not the
             *  coach's own pin. */
            boolean locationFromGym,
            /** Kilometres from the position the client searched from; only on
             *  discovery results that were given one. */
            Double distanceKm,
            /** The cheapest one-to-one price the client can buy right now — the
             *  lower of the in-person and online prices that are set (the gym's
             *  blanket price standing in for a gym coach's own). Only on the
             *  client's recommended list; null when nothing is priced. */
            BigDecimal startingPriceEgp,
            /** Has an open slot later today. Only on the client's recommended
             *  list; null elsewhere. */
            Boolean availableToday,
            /** When the coach signed up — Explore's "New coaches" order. */
            LocalDateTime joinedAt
    ) {
        public CoachProfileResponse withDistance(Double km) {
            return new CoachProfileResponse(id, userId, fullName, bio, photoImage, experienceYears,
                    trainingHistory, experienceDescription, isIndependent, offersOnline, city,
                    approvalStatus, pendingRejectionReason, specialtyNames, gymRevenueSharePercentage,
                    certificationPdfStatus, certificationPdfRejection, dateOfBirth, affiliatedGymDisplay,
                    phoneNumber, averageRating, ratingCount, isVerifiedTopCoach, affiliatedGymId,
                    blockJobOffers, minNoticeHours, inPersonPaused, latitude, longitude, locationFromGym, km,
                    startingPriceEgp, availableToday, joinedAt);
        }

        public CoachProfileResponse withDiscovery(BigDecimal startingPrice, boolean today) {
            return new CoachProfileResponse(id, userId, fullName, bio, photoImage, experienceYears,
                    trainingHistory, experienceDescription, isIndependent, offersOnline, city,
                    approvalStatus, pendingRejectionReason, specialtyNames, gymRevenueSharePercentage,
                    certificationPdfStatus, certificationPdfRejection, dateOfBirth, affiliatedGymDisplay,
                    phoneNumber, averageRating, ratingCount, isVerifiedTopCoach, affiliatedGymId,
                    blockJobOffers, minNoticeHours, inPersonPaused, latitude, longitude, locationFromGym,
                    distanceKm, startingPrice, today, joinedAt);
        }
    }

    /**
     * One place a coach trained clients. Exactly one of gymId / gymName is set:
     * gymId when they picked a gym off the platform list, gymName when they
     * typed somewhere that isn't on it.
     */
    public record TrainingHistoryEntry(
            Long id,
            Long gymId,
            String gymName,      // free text on input; on output, always the display name
            Integer startYear,
            Integer endYear
    ) {}

    /** One trainer or gym the client names — either a platform record by id,
     *  or free text for someone not on the platform. */
    public record TrainingBackgroundEntry(Long id, String name) {}

    public record UpdateCoachSpecialtiesRequest(List<Long> specialtyIds) {}
    public record UpdateClientFitnessGoalsRequest(List<Long> specialtyIds) {}
    public record RejectRequest(String reason) {}
    public record SetGymRevenueShareRequest(BigDecimal percentage) {}

    /** What the COACH keeps of each session price, 0-100. Stored inverted as
     *  CoachProfile.gymRevenueSharePercentage (the gym's cut), which is what
     *  PaymentServiceImpl splits payments by. */
    public record SetCoachSessionShareRequest(BigDecimal coachSharePercentage) {}
}
