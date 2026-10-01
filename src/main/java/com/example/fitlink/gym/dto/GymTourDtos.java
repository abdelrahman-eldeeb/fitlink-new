package com.example.fitlink.gym.dto;

import com.example.fitlink.gym.model.TourStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/** The 360° gym tour (phase_cb). Angles are radians throughout: yaw in
 *  [0, 2π) clockwise from the panorama's centre, pitch in [-π/2, π/2]. */
public final class GymTourDtos {
    private GymTourDtos() {}

    public static final int AREA_NAME_MAX = 200;
    public static final int LABEL_MAX = 60;

    /**
     * The whole tour in one read, so the viewer can walk it without a request
     * per step. {@code id} is null for a gym that has no tour yet (admin only
     * sees that; everyone else gets 404).
     */
    public record GymTourResponse(
            Long id, Long gymId, TourStatus status, Long startAreaId,
            LocalDateTime publishedAt, List<TourAreaResponse> areas) {}

    public record TourAreaResponse(
            Long id, String areaName,
            String panoramaUrl,   // public R2 URL (or a pre-R2 data URL)
            String thumbnailUrl,  // null for areas uploaded before thumbnails
            double initialYaw, double initialPitch, int orderIndex,
            List<TourLinkResponse> links) {}

    public record TourLinkResponse(
            Long id, Long toAreaId, String toAreaName, double yaw, double pitch,
            String label) {}

    /** A new scene. Both images arrive as data URLs; the thumbnail is the
     *  same picture, small, made by the browser. */
    public record CreateTourAreaRequest(
            @NotBlank(message = "Give this area a name.")
            @Size(max = AREA_NAME_MAX, message = "An area name can be at most " + AREA_NAME_MAX + " characters.")
            String areaName,
            @NotBlank(message = "Choose a 360° panorama image.") String panoramaImage,
            String thumbnailImage) {}

    /** Every field optional: null leaves it as it is. A new panorama comes
     *  with its thumbnail. */
    public record UpdateTourAreaRequest(
            @Size(min = 1, max = AREA_NAME_MAX,
                    message = "An area name must be 1 to " + AREA_NAME_MAX + " characters.")
            String areaName,
            String panoramaImage,
            String thumbnailImage,
            Double initialYaw,
            Double initialPitch) {}

    /** A hotspot. The editor sends where the admin clicked; the label is
     *  optional (the destination's name is shown when it is blank).
     *  {@code withReturn} (new arrows only) also draws the way back in the
     *  destination, unless it already has one. */
    public record SaveTourLinkRequest(
            @NotNull(message = "Choose where this arrow leads.") Long toAreaId,
            @NotNull(message = "Place the arrow on the panorama.") Double yaw,
            @NotNull(message = "Place the arrow on the panorama.") Double pitch,
            @Size(max = LABEL_MAX, message = "A label can be at most " + LABEL_MAX + " characters.")
            String label,
            Boolean withReturn) {}

    public record SetStartAreaRequest(
            @NotNull(message = "Choose the area visitors start in.") Long areaId) {}
}
