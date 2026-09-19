package com.example.fitlink.gym.model;

import com.example.fitlink.specialty.model.Specialty;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * An open coaching role posted by a gym (US-03c), discoverable by coaches
 * searching for affiliations (US-03b).
 */
@Entity
@Table(name = "gym_positions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GymPosition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    @Column(nullable = false, length = 150)
    private String title;

    // Tags this posting with a discipline (e.g. "Padel Conditioning") so
    // coaches browsing open positions (US-03b) can filter to ones matching
    // their specialty. Nullable - a gym can post a generic role with no
    // specific specialty attached.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "specialty_id")
    private Specialty specialty;

    @Column(length = 1000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PositionStatus status = PositionStatus.OPEN;

    /** Closed by its gym's suspension, not by the gym (phase_bm): reinstating
     *  the gym reopens it and clears this. */
    @Column(name = "closed_by_suspension", nullable = false)
    @Builder.Default
    private Boolean closedBySuspension = false;

    /**
     * How many coaches this position actually needs (e.g. a gym wanting
     * 4 S&C trainers posts ONE GymPosition with requiredCount=4, not four
     * separate postings). Defaults to 1 - the common case of one open role.
     * The position only auto-closes once this many applications have been
     * ACCEPTED (see CoachApplicationServiceImpl.review()).
     */
    @Column(name = "required_count", nullable = false)
    @Builder.Default
    private Integer requiredCount = 1;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
