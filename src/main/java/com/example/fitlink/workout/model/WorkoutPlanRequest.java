package com.example.fitlink.workout.model;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * A client asking their coach to write the {@link WorkoutPlan} for one booked
 * online session.
 *
 * <p>Keyed on the booking exactly as the plan itself is — a request is a plan
 * that hasn't been written yet. Kept as its own row rather than an empty plan
 * so that "no plan yet" and "a plan with nothing in it" stay different things,
 * the same call {@code DietPlanRequest} makes against {@code DietPlan}.
 *
 * <p>Client and coach are denormalised off the booking so the coach's badge
 * query and the client's list don't have to join through it.
 */
@Entity
@Table(name = "workout_plan_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkoutPlanRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false, unique = true)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private WorkoutPlanRequestStatus status = WorkoutPlanRequestStatus.PENDING;

    /** The client's own message — an injury, equipment they do or don't have,
     *  what they want out of the session. */
    @Column(length = 500)
    private String note;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;
}
