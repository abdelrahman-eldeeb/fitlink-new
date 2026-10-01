package com.example.fitlink.gym.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * A navigation hotspot: an arrow drawn inside one {@link GymArea}'s panorama
 * at ({@link #yaw}, {@link #pitch}) that walks the visitor into another area
 * of the same gym (e.g. Entrance → Reception). At most one per destination.
 */
@Entity
@Table(name = "gym_area_links")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class GymAreaLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_area_id", nullable = false)
    private GymArea fromArea;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_area_id", nullable = false)
    private GymArea toArea;

    /** Where the arrow sits, in radians: yaw in [0, 2π), pitch in [-π/2, π/2].
     *  Placed by clicking the panorama in the admin editor (phase_cb). */
    @Column(name = "yaw", nullable = false)
    private Double yaw;

    @Column(name = "pitch", nullable = false)
    private Double pitch;

    /** Shown under the arrow; null means the destination area's name. */
    @Column(name = "label", length = 60)
    private String label;

    /** Links drawn before phase_cb, when an arrow could only point one of four
     *  ways; backfilled into {@link #yaw} and no longer written. */
    @Enumerated(EnumType.STRING)
    @Column(name = "direction", length = 20)
    private TourDirection direction;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
