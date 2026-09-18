package com.example.fitlink.promo.model;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

/** US-17/US-18a — admin-managed discount code, optionally scoped to one coach,
 *  one gym or a list of clients (phase_ay). */
@Entity
@Table(name = "promo_codes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromoCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "discount_type", nullable = false, length = 15)
    private DiscountType discountType;

    @Column(name = "discount_value", nullable = false, precision = 10, scale = 2)
    private BigDecimal discountValue;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private PromoScope scope;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id")
    private CoachProfile coach;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id")
    private Gym gym;

    /** US-47b — set only for scope = CLIENT; the one client allowed to redeem it. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_client_profile_id")
    private ClientProfile ownerClientProfile;

    /** phase_ay — set only for scope = CLIENT_LIST; the clients allowed to
     *  redeem it. Fixed when the code is made. */
    @ManyToMany(fetch = FetchType.LAZY)
    @org.hibernate.annotations.BatchSize(size = 50)
    @JoinTable(name = "promo_code_clients",
            joinColumns = @JoinColumn(name = "promo_code_id"),
            inverseJoinColumns = @JoinColumn(name = "client_profile_id"))
    @Builder.Default
    private Set<ClientProfile> allowedClients = new LinkedHashSet<>();

    /** US-47b — once true and this code has one redemption, no more are allowed.
     *  Shorthand for maxRedemptions = 1; ReferralServiceImpl sets it by name
     *  when it mints a welcome code. */
    @Column(name = "single_use", nullable = false)
    @Builder.Default
    private Boolean singleUse = false;

    /** phase_ap — total redemptions allowed across everyone. Null = unlimited.
     *  Enforced under a lock on this row, so "at most N" actually holds when
     *  two clients redeem at once; see PromoRedemptionServiceImpl.redeem. */
    @Column(name = "max_redemptions")
    private Integer maxRedemptions;

    /** phase_ap — redemptions allowed to any ONE client. Null = unlimited.
     *  Defaults to 1: before this existed a reusable code could be redeemed by
     *  the same client on every booking they ever made. */
    @Column(name = "max_per_client")
    @Builder.Default
    private Integer maxPerClient = 1;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
