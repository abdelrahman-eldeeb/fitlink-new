package com.example.fitlink.workout.model;

import jakarta.persistence.*;
import lombok.*;

/** A single exercise line item within a WorkoutPlan (US-07a). */
@Entity
@Table(name = "exercises")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Exercise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workout_plan_id", nullable = false)
    private WorkoutPlan workoutPlan;

    @Column(nullable = false, length = 150)
    private String name;

    private Integer sets;

    private Integer reps;

    @Column(name = "rest_seconds")
    private Integer restSeconds;

    @Column(length = 500)
    private String notes;

    @Column(name = "order_index", nullable = false)
    private Integer orderIndex;
}
