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
 * One day's shopping for one client — either the list their coach wrote for
 * that day or the one they wrote themselves, never both. Items are owned and
 * cascaded by this entity, exactly as {@link DietPlan} owns its food.
 *
 * <p>The unique index on (client, listDate) is the one-list-per-day rule. It is
 * a separate index on a separate table from the diet plan's, so a client can
 * hold a plan and a list for the same day — they answer different questions
 * about it.
 */
@Entity
@Table(name = "grocery_lists")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroceryList {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    /** The author on a COACH list, null on the client's own. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id")
    private CoachProfile coach;

    /** Which purchase entitled the client to this list — audit only, and null
     *  on a client's own list, which needs no entitlement. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_package_id")
    private ClientPackage clientPackage;

    /** The day the shopping is for. */
    @Column(name = "list_date", nullable = false)
    private LocalDate listDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private DietPlanSource source;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(length = 2000)
    private String notes;

    /** Set when the client marks the shopping done. */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @OneToMany(mappedBy = "groceryList", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orderIndex ASC")
    @Builder.Default
    private List<GroceryItem> items = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** Which list this belongs in as of right now — same derivation
     *  {@link DietPlan#bucket()} uses, and stored nowhere for the same reason. */
    public DietPlanBucket bucket() {
        return bucketOn(LocalDate.now());
    }

    /** Same rule against an explicit "today", so a whole page can be classified
     *  against one date instead of re-reading the clock per row. */
    public DietPlanBucket bucketOn(LocalDate today) {
        if (completedAt != null) return DietPlanBucket.COMPLETED;
        return listDate.isBefore(today) ? DietPlanBucket.UNUSED : DietPlanBucket.UPCOMING;
    }

    /** How far through the shopping the client is. Drives the progress line on
     *  the list, and is deliberately not the same thing as {@code completedAt}:
     *  ticking the last item is a statement about the items, marking the list
     *  shopped is a statement about the trip. */
    public long purchasedCount() {
        return items.stream().filter(GroceryItem::isPurchased).count();
    }
}
