package com.example.fitlink.workout.model;

import jakarta.persistence.*;
import lombok.*;

/** A single exercise line item within a WorkoutTemplate (US-07b). */
@Entity
@Table(name = "template_exercises")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TemplateExercise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workout_template_id", nullable = false)
    private WorkoutTemplate template;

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
