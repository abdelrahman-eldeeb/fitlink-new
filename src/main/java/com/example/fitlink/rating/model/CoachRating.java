package com.example.fitlink.rating.model;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** US-13a — one star rating + optional review per completed booking, or per
 *  attended gym class for the coach who ran it (US-57c). Exactly one of
 *  {@code booking} / {@code classRegistration} is set; both carry a unique
 *  constraint so a given session or class can only be rated once. */
@Entity
@Table(name = "coach_ratings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CoachRating {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Null when this rating came from a gym class rather than a 1:1 booking. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", unique = true)
    private Booking booking;

    /** Set instead of {@link #booking} when the client rated a gym class that
     *  this coach ran — the same star value also produces a GymRating. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_registration_id", unique = true)
    private ClassRegistration classRegistration;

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
