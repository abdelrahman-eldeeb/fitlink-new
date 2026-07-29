package com.example.fitlink.loyalty.model;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** US-49b — admin-configured perk clients can redeem loyalty points for,
 *  in agreement with a coach or gym partner (or funded platform-wide). */
@Entity
@Table(name = "loyalty_perks")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoyaltyPerk {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "point_cost", nullable = false)
    private Integer pointCost;

    /** Total redemptions allowed across all clients combined; null = unlimited. */
    @Column(name = "redemption_limit")
    private Integer redemptionLimit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private LoyaltyPerkScope scope;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id")
    private CoachProfile coach;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id")
    private Gym gym;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
