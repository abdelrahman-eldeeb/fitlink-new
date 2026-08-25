package com.example.fitlink.nutrition.model;

import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * A reusable day of food owned by a coach, with no client and no date — the
 * nutrition counterpart to {@link com.example.fitlink.workout.model.WorkoutTemplate}.
 *
 * <p>Copied into a {@link DietPlan} when the coach writes for someone, never
 * linked to one: editing a template afterwards must not rewrite the plans
 * already sent out, and a client following last week's plan should still see
 * what they were actually given.
 */
@Entity
@Table(name = "diet_templates")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DietTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(length = 2000)
    private String notes;

    @OneToMany(mappedBy = "template", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orderIndex ASC")
    @Builder.Default
    private List<DietTemplateItem> items = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
