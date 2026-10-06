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
            Boolean autoAssignCoaches,
            /** The gym's registered location — fixed, set only by the gym
             *  (PUT /api/gyms/{id}/location). Null until it drops a pin. */
            Double latitude,
            Double longitude,
            /** Kilometres from the position the client searched from; only on
             *  discovery results that were given one, null otherwise. The
             *  client's own coordinates are never part of a response. */
            Double distanceKm,
            /** The cheapest gym-wide membership, as a monthly equivalent (price
             *  × 30 / duration, rounded up to a whole pound). Only on client
             *  gym search; null when the gym sells no active gym-wide tier. */
            java.math.BigDecimal startingMonthlyPriceEgp
    ) {
        public GymResponse withDistance(Double km) {
            return new GymResponse(id, businessName, buildingNumber, streetName, area, address, city,
                    governorate, googleMapsUrl, bio, coverImage, approvalStatus, pendingRejectionReason,
                    averageRating, ratingCount, autoAssignCoaches, latitude, longitude, km,
                    startingMonthlyPriceEgp);
        }

        public GymResponse withMonthlyPrice(java.math.BigDecimal monthly) {
            return new GymResponse(id, businessName, buildingNumber, streetName, area, address, city,
                    governorate, googleMapsUrl, bio, coverImage, approvalStatus, pendingRejectionReason,
                    averageRating, ratingCount, autoAssignCoaches, latitude, longitude, distanceKm, monthly);
        }
    }

    /**
     * A gym as the signed-out coach sign-up form needs it: enough to pick one
     * from a list, and nothing else. Served by the public
     * {@code GET /api/gyms/directory}, so it deliberately leaves out everything
     * {@link GymResponse} carries about approval, rejection, address, imagery
     * and ratings. Approved gyms only.
     *
     * <p>latitude/longitude are the gym's pin (null until it sets one) — the
     * same public venue location Explore's map shows. Coach sign-up uses them
     * to show a coach picking this gym where they will be found, since a
     * coach at a FitLink gym is placed at it rather than dropping a pin.
     */
    public record GymDirectoryEntry(Long id, String businessName, String city,
                                    Double latitude, Double longitude) {}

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
