package com.example.fitlink.nutrition.model;

import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * One day's eating for one client — either the plan their coach wrote for that
 * day or the food they logged themselves, never both. Food items are owned and
 * cascaded by this entity, the same shape workout plans use for exercises.
 *
 * <p>The unique index on (client, planDate) is the one-plan-per-day rule; the
 * client picks the date first and the plan hangs off it.
 */
@Entity
@Table(name = "diet_plans")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DietPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    /** The author on a COACH plan, null on the client's own log. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id")
    private CoachProfile coach;

    /** Which purchase entitled the client to this plan — audit only, and null
     *  on an own-log, which needs no entitlement. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_package_id")
    private ClientPackage clientPackage;

    @Column(name = "plan_date", nullable = false)
    private LocalDate planDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private DietPlanSource source;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(length = 2000)
    private String notes;

    /** Set when the client marks the day done. Once the day has passed without
     *  this being set the plan is UNUSED and it can never be set — see
     *  {@link #bucket()}. */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @OneToMany(mappedBy = "dietPlan", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orderIndex ASC")
    @Builder.Default
    private List<DietFoodItem> foodItems = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Which list this plan belongs in, as of right now.
     *
     * <p>Completed wins outright — a plan the client ticked off stays ticked off
     * forever, whatever the date does afterwards. Otherwise the date decides:
     * still to come (or today) is UPCOMING, already gone is UNUSED.
     */
    public DietPlanBucket bucket() {
        return bucketOn(LocalDate.now());
    }

    /** Same rule against an explicit "today", so the service can classify a
     *  whole list against one date instead of re-reading the clock per row. */
    public DietPlanBucket bucketOn(LocalDate today) {
        if (completedAt != null) return DietPlanBucket.COMPLETED;
        return planDate.isBefore(today) ? DietPlanBucket.UNUSED : DietPlanBucket.UPCOMING;
    }
}
