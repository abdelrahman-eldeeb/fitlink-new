package com.example.fitlink.rating.dto;

import java.time.LocalDateTime;

public final class RatingDtos {
    private RatingDtos() {}

    public record SubmitCoachRatingRequest(Long clientProfileId, Integer stars, String reviewText) {}

    public record SubmitGymRatingRequest(Long clientProfileId, Integer stars, String reviewText) {}

    public record CoachRatingResponse(
            Long id,
            Long bookingId,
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
}
