package com.example.fitlink.rating.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class RatingDtos {
    private RatingDtos() {}

    /**
     * Every rating this client has already submitted, keyed by the thing rated.
     *
     * The cards for a completed session, class, package or membership each show
     * the client's own stars back instead of offering the input a second time,
     * and the server is the only place that knows which of them were actually
     * rated — the popup's localStorage "rated" set is per-device and records a
     * skip as an answer, so it can neither supply the star value nor be trusted
     * on a second device.
     */
    public record MyRatingsResponse(
            /** bookingId -> stars */
            Map<Long, Integer> sessionStars,
            /** classRegistrationId -> stars */
            Map<Long, Integer> classStars,
            /** clientPackageId -> stars */
            Map<Long, Integer> packageStars,
            /** clientMembershipId -> stars */
            Map<Long, Integer> membershipStars,
            /**
             * Coaches and gyms this client has already spent their one written
             * review on. Batched here so a card can hide its review box instead
             * of taking prose the server will silently drop — the same thing
             * the popup uses /review-eligibility for, but for a whole page at
             * once rather than one target at a time.
             *
             * Stars are never capped, so these say nothing about rating itself.
             * They also do not apply to package or membership reviews, which
             * are currently uncapped — see MyRatingsServiceImpl.
             */
            List<Long> reviewedCoachIds,
            List<Long> reviewedGymIds
    ) {}

    /** stars mirrors the 1..5 check the services already make; the constraint
     *  states it once instead of three times, and rejects it before a
     *  transaction opens. The service checks stay as defence in depth. */
    public record SubmitCoachRatingRequest(
            @NotNull(message = "A client profile is required.") Long clientProfileId,
            @NotNull(message = "Choose a star rating.")
            @Min(value = 1, message = "A rating must be between 1 and 5 stars.")
            @Max(value = 5, message = "A rating must be between 1 and 5 stars.") Integer stars,
            @Size(max = 2000, message = "A review can be at most 2,000 characters.") String reviewText) {}

    public record SubmitGymRatingRequest(
            @NotNull(message = "A client profile is required.") Long clientProfileId,
            @NotNull(message = "Choose a star rating.")
            @Min(value = 1, message = "A rating must be between 1 and 5 stars.")
            @Max(value = 5, message = "A rating must be between 1 and 5 stars.") Integer stars,
            @Size(max = 2000, message = "A review can be at most 2,000 characters.") String reviewText) {}

    /** Whether this client still has their one written review left for each
     *  target. Stars are always allowed; only the prose is capped. */
    public record ReviewEligibilityResponse(
            Boolean canReviewCoach,
            Boolean canReviewGym
    ) {}

    public record CoachRatingResponse(
            Long id,
            /** Set for a 1:1 session rating; null when the rating came from a class. */
            Long bookingId,
            /** Set for a gym-class rating; null when the rating came from a booking. */
            Long classRegistrationId,
            Long clientProfileId,
            String clientFullName,
            Long coachProfileId,
            Integer stars,
            String reviewText,
            LocalDateTime createdAt
    ) {}

    public record GymRatingResponse(
            Long id,
            /** Set for a class rating; null when the rating came from a membership. */
            Long classRegistrationId,
            /** Set for a membership rating; null when it came from a class. */
            Long clientMembershipId,
            Long clientProfileId,
            String clientFullName,
            Long gymId,
            Integer stars,
            String reviewText,
            LocalDateTime createdAt
    ) {}

    public record SubmitPackageRatingRequest(
            @NotNull(message = "A client profile is required.") Long clientProfileId,
            @NotNull(message = "Choose a star rating.")
            @Min(value = 1, message = "A rating must be between 1 and 5 stars.")
            @Max(value = 5, message = "A rating must be between 1 and 5 stars.") Integer stars,
            @Size(max = 2000, message = "A review can be at most 2,000 characters.") String reviewText) {}

    public record PackageRatingResponse(
            Long id,
            Long clientPackageId,
            Long clientProfileId,
            String clientFullName,
            Long coachProfileId,
            Integer stars,
            String reviewText,
            LocalDateTime createdAt
    ) {}

    /** US-34 — one shape for the admin moderation queue, regardless of which
     *  of the three rating tables the flagged review actually lives in.
     *  reviewType is "COACH", "GYM", or "PACKAGE"; use it + id together to
     *  approve/reject the right row. */
    public record ModeratedReviewResponse(
            Long id,
            String reviewType,
            String targetName,
            String clientFullName,
            Integer stars,
            String reviewText,
            LocalDateTime createdAt
    ) {}
}
