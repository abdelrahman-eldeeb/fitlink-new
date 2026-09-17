package com.example.fitlink.gym.dto;

import java.util.List;

public final class GymDtos {
    private GymDtos() {}

    /** See UserDtos.RegisterClientRequest for how googleIdToken is used. */
    public record RegisterGymRequest(
            String googleIdToken,
            String password,
            String email,
            String fullName,
            String phoneNumber,
            java.time.LocalDate dateOfBirth,
            String gender,
            String businessName,
            String registrationNumber,
            String buildingNumber,
            String streetName,
            String area,
            String city,
            String governorate,
            String googleMapsUrl,
            Double latitude,
            Double longitude
    ) {}

    public record GymResponse(
            Long id,
            String businessName,
            String buildingNumber,
            String streetName,
            String area,
            String address,
            String city,
            String governorate,
            String googleMapsUrl,
            String bio,
            String coverImage,
            String approvalStatus,
            String pendingRejectionReason,
            java.math.BigDecimal averageRating,   // US-13b — null until first rating
            Integer ratingCount,
            Boolean autoAssignCoaches
    ) {}

    /**
     * A gym as the signed-out coach sign-up form needs it: enough to pick one
     * from a list, and nothing else. Served by the public
     * {@code GET /api/gyms/directory}, so it deliberately leaves out everything
     * {@link GymResponse} carries about approval, rejection, address, imagery
     * and ratings. Approved gyms only.
     */
    public record GymDirectoryEntry(Long id, String businessName, String city) {}

    public record UpdateGymRequest(
            String businessName,
            String buildingNumber,
            String streetName,
            String area,
            String city,
            String governorate,
            String googleMapsUrl,
            String bio,
            String coverImage,
            Boolean autoAssignCoaches
    ) {}

    public record CreateGymPositionRequest(
            String title,
            Long specialtyId,
            String description,
            Integer requiredCount
    ) {}

    public record GymPositionResponse(
            Long id,
            String title,
            Long gymId,
            String gymName,
            String gymCity,
            java.math.BigDecimal gymAverageRating,
            String specialtyName,
            String status,
            Integer requiredCount,
            long acceptedCount
    ) {}

    public record ReviewApplicationRequest(String decision) {}

    public record CoachApplicationResponse(
            Long id,
            Long gymPositionId,
            Long coachProfileId,
            String coachFullName,
            String coachPhoneNumber,
            String status
    ) {}

    public record SetGymRevenueShareRequest(java.math.BigDecimal percentage) {}
}
