package com.example.fitlink.gym.model;

import com.example.fitlink.common.validation.StoredUrlPolicy;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * One 360° panorama for a gym (US-28a/US-28b). A gym with a single row is a
 * single-panorama tour; multiple rows let the client browse named areas
 * (weights room, pool, cardio, ...) - both stories share this one model.
 */
@Entity
@Table(name = "gym_areas")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class GymArea {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    @Column(name = "area_name", nullable = false, length = 200)
    private String areaName;

    /** Base64-encoded 360° equirectangular image (data URL) — rows from before R2 only. */
    @Column(name = "panorama_image", columnDefinition = "TEXT")
    private String panoramaImage;

    /** The file in R2 (phase_bz). When set it wins over {@link #panoramaImage}, which
     *  only still holds a value for rows created before R2. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "panorama_file_id")
    private com.example.fitlink.file.model.StoredFile panoramaFile;

    /** A small copy of the panorama for lists and the area picker (phase_cb);
     *  null for areas added before thumbnails existed. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "thumbnail_file_id")
    private com.example.fitlink.file.model.StoredFile thumbnailFile;

    @Column(name = "order_index", nullable = false)
    @Builder.Default
    private Integer orderIndex = 0;

    /** The direction a visitor faces on arriving here, in radians: yaw in
     *  [0, 2π), pitch in [-π/2, π/2]. Set by admin from the viewer. */
    @Column(name = "initial_yaw", nullable = false)
    @Builder.Default
    private Double initialYaw = 0.0;

    @Column(name = "initial_pitch", nullable = false)
    @Builder.Default
    private Double initialPitch = 0.0;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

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
        StoredUrlPolicy.validate(panoramaImage, "Panorama image URL");
    }

}
