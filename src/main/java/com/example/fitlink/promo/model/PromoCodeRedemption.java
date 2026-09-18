package com.example.fitlink.promo.model;

import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** US-18b — one row per redemption, for usage analytics. contextType+contextId is a
 *  lightweight polymorphic reference (no FK possible across 4 unrelated tables) —
 *  this table is analytics/audit only. */
@Entity
@Table(name = "promo_code_redemptions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromoCodeRedemption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "promo_code_id", nullable = false)
    private PromoCode promoCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @Enumerated(EnumType.STRING)
    @Column(name = "context_type", nullable = false, length = 20)
    private PromoContextType contextType;

    @Column(name = "context_id", nullable = false)
    private Long contextId;

    @Column(name = "discount_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal discountAmount;

    @CreationTimestamp
    @Column(name = "redeemed_at", updatable = false)
    private LocalDateTime redeemedAt;

    /** phase_av — set when the booking, class place, package or membership this
     *  paid for was cancelled. Null while it still stands. Set once: see
     *  PromoCodeRedemptionRepository.closeOpen. */
    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    /** phase_av — whether that cancellation gave the use back. A returned use
     *  stops counting toward every limit on the code; the row stays as the
     *  record that it was redeemed. */
    @Column(name = "use_returned", nullable = false)
    @Builder.Default
    private Boolean useReturned = false;
}
