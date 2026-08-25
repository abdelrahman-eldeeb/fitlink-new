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
 * A client asking their coach for a diet plan on a given day, off the back of a
 * package that includes one. One live request per day — a DECLINED one is
 * excluded from that rule so the day can be asked for again.
 *
 * <p>Kept separate from {@link DietPlan} rather than modelled as an empty plan
 * awaiting content: an unanswered request has no food in it and must not
 * occupy the day, or the client could neither log their own food for that day
 * nor see the day as free.
 */
@Entity
@Table(name = "diet_plan_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DietPlanRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    /** The package being drawn on. Re-checked at fulfilment time, not just at
     *  request time — a package can run out while a request is still open. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_package_id", nullable = false)
    private ClientPackage clientPackage;

    @Column(name = "plan_date", nullable = false)
    private LocalDate planDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private DietPlanRequestStatus status = DietPlanRequestStatus.PENDING;

    /** The client's own message — allergies, a travel day, a training day. */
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
