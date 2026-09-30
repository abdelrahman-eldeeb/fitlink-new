package com.example.fitlink.gym.model;

import com.example.fitlink.common.validation.StoredUrlPolicy;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * The gym as a business entity (US-01c) - distinct from the User who manages it.
 * Requires admin approval before being listed (US-10a), same as coaches.
 */
@Entity
@Table(name = "gyms")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Gym {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The user who registered/manages this gym. @ManyToOne because in
    // theory one manager User could run multiple Gym rows, even though our
    // current registration flow only ever creates one.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_user_id", nullable = false)
    private User manager;

    @Column(name = "business_name", nullable = false, length = 200)
    private String businessName;

    // The gym's official commercial/business registration number (issued by
    // the Egyptian government). Admin checks this during US-10a approval to
    // confirm it's a real, legally registered business.
    @Column(name = "registration_number", nullable = false, length = 100)
    private String registrationNumber;

    // Structured address
    @Column(name = "building_number", length = 50)
    private String buildingNumber;

    @Column(name = "street_name", length = 200)
    private String streetName;

    @Column(name = "area", length = 200)
    private String area;

    @Column(length = 500)
    private String address; // legacy display field

    @Column(nullable = false, length = 100)
    private String city;

    @Column(length = 100)
    private String governorate;

    @Column(name = "google_maps_url", length = 500)
    private String googleMapsUrl;

    /** Brief gym-written introduction shown on the client-facing profile. */
    @Column(length = 2000)
    private String bio;

    /**
     * Base64-encoded cover photo (data URL), shown on venue cards and at the top
     * of the gym's profile. Stored inline like GymArea.panoramaImage rather than
     * as a file reference — there is no object store in this deployment.
     */
    @Column(name = "cover_image", columnDefinition = "TEXT")
    private String coverImage;

    /** The file in R2 (phase_bz). When set it wins over {@link #coverImage}, which
     *  only still holds a value for rows created before R2. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cover_file_id")
    private com.example.fitlink.file.model.StoredFile coverFile;

    private Double latitude;
    private Double longitude;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false, length = 20)
    @Builder.Default
    private ApprovalStatus approvalStatus = ApprovalStatus.PENDING;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "rejection_seen", nullable = false)
    @Builder.Default
    private Boolean rejectionSeen = false;

    /** US-13b — denormalized from gym_ratings, recomputed on each new rating. */
    @Column(name = "average_rating", precision = 3, scale = 2)
    private java.math.BigDecimal averageRating;

    @Column(name = "rating_count", nullable = false)
    @Builder.Default
    private Integer ratingCount = 0;

    /** true (default) = a client's/class's "no coach chosen" pick is filled
     *  in automatically (random affiliated coach); false = the gym insists
     *  on manually assigning a coach for every session and class. */
    @Column(name = "auto_assign_coaches", nullable = false)
    @Builder.Default
    private Boolean autoAssignCoaches = true;

    /** US-62b — mirrors ClientProfile/CoachProfile.creditBalance; debited
     *  when the gym deactivates a class within 2 hours of its start, credited
     *  with its cut of affiliated coaches' sessions and packages, its share of
     *  class places, and the whole fee for every membership it sells. */
    @Column(name = "credit_balance", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private java.math.BigDecimal creditBalance = java.math.BigDecimal.ZERO;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /**
     * The last line of defence, and the only one that cannot be walked past.
     *
     * <p>Validating at the service was correct and incomplete: it holds for the
     * call sites that exist, and says nothing about the next endpoint, the next
     * admin tool or the next import script. Hibernate runs this on every insert
     * and update, so the rule belongs to the data rather than to whoever
     * remembered to call it.
     *
     * <p>Verified against the live database before this was added — every
     * existing row already conforms, so no stored record becomes unsaveable.
     */
    @jakarta.persistence.PrePersist
    @jakarta.persistence.PreUpdate
    void validateStoredMedia() {
        StoredUrlPolicy.validate(coverImage, "Cover image URL");
        StoredUrlPolicy.validate(googleMapsUrl, "Google Maps URL");
    }

}
