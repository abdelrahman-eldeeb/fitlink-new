package com.example.fitlink.workout.model;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** US-56 — a client's own record of what they actually did in one booked
 *  session, separate from the coach's planned WorkoutPlan for that same
 *  booking. Only submittable once the coach has opted in
 *  (CoachProfile.allowClientWorkoutLogging) and the session has started. */
@Entity
@Table(name = "workout_logs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class WorkoutLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false, unique = true)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @OneToMany(mappedBy = "workoutLog", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orderIndex ASC")
    @Builder.Default
    private List<LoggedExercise> exercises = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** Set explicitly in WorkoutLogServiceImpl on every upsert — @UpdateTimestamp
     *  won't fire here since clearing/re-adding the exercises collection doesn't
     *  dirty any of this entity's own mapped columns. */
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
