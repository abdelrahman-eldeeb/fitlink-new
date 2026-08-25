package com.example.fitlink.nutrition.model;

import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A client asking their coach for a grocery list on a given day, off the back
 * of a package that includes a diet plan. One live request per day, with
 * DECLINED excluded from that rule so the day can be asked for again.
 *
 * <p>Separate from {@link GroceryList} for the reason {@link DietPlanRequest}
 * is separate from {@link DietPlan}: an unanswered request holds nothing to buy
 * and must not occupy the day, or the client could neither write their own list
 * for it nor see the day as free.
 */
@Entity
@Table(name = "grocery_list_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroceryListRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    /** The package being drawn on. Re-checked at fulfilment time, not only at
     *  request time — a package can run out while a request is still open. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_package_id", nullable = false)
    private ClientPackage clientPackage;

    @Column(name = "list_date", nullable = false)
    private LocalDate listDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private DietPlanRequestStatus status = DietPlanRequestStatus.PENDING;

    /** The client's own message — a budget, a household size, an allergy. */
    @Column(length = 500)
    private String note;

    @Column(name = "decline_reason", length = 300)
    private String declineReason;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;
}
