package com.example.fitlink.banner.dto;

import com.example.fitlink.banner.model.Banner;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

public final class BannerDtos {
    private BannerDtos() {}

    /**
     * Create and edit share one shape. On edit a null {@code image} keeps the
     * current one, so saving a text change does not re-upload the picture.
     * Enum fields travel as strings so an unknown value gets a sentence, not a
     * Jackson 400 naming a Java type.
     */
    public record SaveBannerRequest(
            @NotBlank(message = "Choose whose home page this banner is on.") String audience,
            @NotBlank(message = "Choose the banner's language.") String language,
            @NotBlank(message = "Enter a title.")
            @Size(max = Banner.TITLE_MAX, message = "A title can be at most " + Banner.TITLE_MAX + " characters.")
            String title,
            @Size(max = Banner.DESCRIPTION_MAX,
                    message = "A description can be at most " + Banner.DESCRIPTION_MAX + " characters.")
            String description,
            String image,
            @Size(max = Banner.CTA_MAX, message = "Button text can be at most " + Banner.CTA_MAX + " characters.")
            String ctaText,
            @NotBlank(message = "Choose where the button goes.") String destinationType,
            Long destinationId,
            @NotBlank(message = "Choose Active or Inactive.") String status,
            LocalDateTime startsAt,
            LocalDateTime endsAt
    ) {}

    public record UpdateBannerStatusRequest(
            @NotBlank(message = "Choose Active or Inactive.") String status) {}

    /** The whole of one audience's banners in one language, in their new order. */
    public record ReorderBannersRequest(
            @NotBlank(message = "Choose whose banners to reorder.") String audience,
            @NotBlank(message = "Choose which language's banners to reorder.") String language,
            @NotEmpty(message = "List the banners in their new order.") List<Long> bannerIds) {}

    /** A record a banner can point at, as the admin picker and table show it. */
    public record TargetOption(Long id, String label, String detail) {}

    /** What a home page renders. {@code gymId} is set for CLASS_DETAILS only:
     *  a class opens on its gym's timetable, which is addressed by gym. */
    public record BannerResponse(
            Long id,
            String audience,
            String language,
            String title,
            String description,
            String image,
            String ctaText,
            String destinationType,
            Long destinationId,
            Long gymId,
            Integer displayOrder
    ) {}

    /**
     * The admin table's row. {@code visibility} is the one word the table
     * needs — LIVE, SCHEDULED, EXPIRED, INACTIVE, or TARGET_UNAVAILABLE when the
     * coach / gym / class it opens is no longer open to clients.
     */
    public record AdminBannerResponse(
            Long id,
            String audience,
            String language,
            String title,
            String description,
            String image,
            String ctaText,
            String destinationType,
            Long destinationId,
            String destinationLabel,
            Long gymId,
            Integer displayOrder,
            String status,
            String visibility,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {}
}
