package com.example.fitlink.rating.dto;

import java.time.LocalDateTime;

public final class RatingDtos {
    private RatingDtos() {}

    public record SubmitCoachRatingRequest(Long clientProfileId, Integer stars, String reviewText) {}

    public record SubmitGymRatingRequest(Long clientProfileId, Integer stars, String reviewText) {}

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
            Long classRegistrationId,
            Long clientProfileId,
            String clientFullName,
            Long gymId,
            Integer stars,
            String reviewText,
            LocalDateTime createdAt
    ) {}

    public record SubmitPackageRatingRequest(Long clientProfileId, Integer stars, String reviewText) {}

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
