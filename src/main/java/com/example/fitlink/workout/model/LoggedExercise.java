package com.example.fitlink.workout.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** A single exercise line item within a client's WorkoutLog (US-56). */
@Entity
@Table(name = "logged_exercises")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoggedExercise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workout_log_id", nullable = false)
    private WorkoutLog workoutLog;

    @Column(nullable = false, length = 150)
    private String name;

    private Integer sets;

    private Integer reps;

    @Column(precision = 6, scale = 2)
    private BigDecimal weight;

    @Column(length = 500)
    private String notes;

    @Column(name = "order_index", nullable = false)
    private Integer orderIndex;
}
