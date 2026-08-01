package com.example.fitlink.gym.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * A directional connection between two {@link GymArea} panoramas, letting a
 * client "walk" from one to the other (e.g. Entrance --RIGHT--> Dumbbell Rack).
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

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, length = 20)
    private TourDirection direction;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
