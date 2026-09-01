package com.example.fitlink.gym.model;

import com.example.fitlink.common.validation.StoredUrlPolicy;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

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

    /** Base64-encoded 360° equirectangular image (data URL). */
    @Column(name = "panorama_image", nullable = false, columnDefinition = "TEXT")
    private String panoramaImage;

    @Column(name = "order_index", nullable = false)
    @Builder.Default
    private Integer orderIndex = 0;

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
        StoredUrlPolicy.validate(panoramaImage, "Panorama image URL");
    }

}
