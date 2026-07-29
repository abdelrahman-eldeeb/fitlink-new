package com.example.fitlink.loyalty.model;

import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** US-49a/US-50 — one row per redemption; the source of truth for both a
 *  client's own redemption history and a coach/gym's analytics view. */
@Entity
@Table(name = "loyalty_perk_redemptions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoyaltyPerkRedemption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "loyalty_perk_id", nullable = false)
    private LoyaltyPerk perk;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @Column(name = "points_spent", nullable = false)
    private Integer pointsSpent;

    @CreationTimestamp
    @Column(name = "redeemed_at", updatable = false)
    private LocalDateTime redeemedAt;
}
