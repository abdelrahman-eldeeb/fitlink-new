package com.example.fitlink.gym.dto;

/** See ARCHITECTURE.md for why DTOs are separate from entities and why
 *  they're nested records inside one class per domain. */
public final class GymDtos {

    private GymDtos() {
    }

    /** US-01c — registers both the manager User and the Gym business entity. */
    public record RegisterGymRequest(
            String googleId,
            String email,
            String fullName,
            String phoneNumber,
            String businessName,
            String registrationNumber,
            String address,
            String city,
            Double latitude,
            Double longitude
    ) {
    }

    public record GymResponse(
            Long id,
            String businessName,
            String city,
            String approvalStatus
    ) {
    }

    /** US-03c — gym posts an open coaching position. requiredCount lets a
     *  gym ask for multiple coaches under one posting (e.g. 4 S&C trainers);
     *  null defaults to 1 in the service layer. */
    public record CreateGymPositionRequest(
            String title,
            Long specialtyId,
            String description,
            Integer requiredCount
    ) {
    }

    public record GymPositionResponse(
            Long id,
            String title,
            String gymName,
            String specialtyName,
            String status,
            Integer requiredCount,
            long acceptedCount
    ) {
    }

    /** US-03c — gym accepts or rejects a pending application. */
    public record ReviewApplicationRequest(
            String decision // "ACCEPTED" or "REJECTED"
    ) {
    }

    public record CoachApplicationResponse(
            Long id,
            Long gymPositionId,
            Long coachProfileId,
            String status
    ) {
    }
}
