package com.example.fitlink.gym.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * A gym's 360° tour (phase_cb): whether it is published and where a visitor
 * lands. The scenes are the gym's {@link GymArea}s and the arrows between them
 * {@link GymAreaLink}s; this row holds only what belongs to the tour as a
 * whole. At most one per gym, created with the first area.
 */
@Entity
@Table(name = "gym_tours")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class GymTour {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id", nullable = false, unique = true)
    private Gym gym;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    @Builder.Default
    private TourStatus status = TourStatus.DRAFT;

    /** Where a visitor lands. Always set while PUBLISHED (chk_gym_tours_published_start). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "start_area_id")
    private GymArea startArea;

    /** When it was last published; kept after an unpublish as history. */
    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
