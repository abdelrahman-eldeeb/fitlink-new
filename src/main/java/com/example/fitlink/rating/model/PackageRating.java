package com.example.fitlink.rating.model;

import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** One star rating + optional review per ended (exhausted/expired) client package.
 *  Always counts toward the coach's aggregate; also counts toward the gym's
 *  aggregate when the coach is gym-affiliated (see RatingAggregateService). */
@Entity
@Table(name = "package_ratings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PackageRating {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_package_id", nullable = false, unique = true)
    private ClientPackage clientPackage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Column(nullable = false)
    private Short stars;

    @Column(name = "review_text", length = 1000)
    private String reviewText;

    /** US-34 — VISIBLE by default; flagged reviews start PENDING until an admin approves them. */
    @Enumerated(EnumType.STRING)
    @Column(name = "moderation_status", nullable = false, length = 10)
    @Builder.Default
    private ModerationStatus moderationStatus = ModerationStatus.VISIBLE;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
