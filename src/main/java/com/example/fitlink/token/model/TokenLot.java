package com.example.fitlink.token.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Tokens that arrived together, at one locked value (owner decision
 * 2026-09-25: "lock the value when bought"). Spending takes the oldest lot
 * first; a refund puts Tokens back into the very lots they came out of.
 *
 * <p>Inserted through this entity and never updated through it:
 * {@code units_remaining} only moves by the conditional UPDATEs in
 * {@link com.example.fitlink.token.repository.TokenLotRepository}, under the
 * wallet's row lock. A managed copy loaded earlier in a transaction would be
 * stale by then, and saving it would write the stale count back.
 */
@Entity
@Table(name = "token_lots")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TokenLot {

    public enum Source { PURCHASE, ADMIN_CREDIT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "client_profile_id", nullable = false, updatable = false)
    private Long clientProfileId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12, updatable = false)
    private Source source;

    @Column(name = "token_purchase_id", updatable = false)
    private Long tokenPurchaseId;

    @Column(name = "units_total", nullable = false, updatable = false)
    private Integer unitsTotal;

    @Column(name = "units_remaining", nullable = false, updatable = false)
    private Integer unitsRemaining;

    @Column(name = "unit_value_egp", nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal unitValueEgp;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
