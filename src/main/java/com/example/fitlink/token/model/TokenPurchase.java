package com.example.fitlink.token.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A card checkout for Tokens (phase_bu). PENDING from the moment the provider
 * is asked for a charge until the server itself has confirmed that charge with
 * the provider — a signed webhook, or a server-to-server verify — and only then
 * PAID, exactly once (TokenPurchaseService.markPaid's conditional UPDATE).
 *
 * <p>The package's Tokens, price and the Token value in force are copied here
 * when the checkout starts: an admin repricing the package or the Token while
 * the client is at the card form changes nothing about this purchase.
 */
@Entity
@Table(name = "token_purchases")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TokenPurchase {

    public enum Status { PENDING, PAID, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "client_profile_id", nullable = false, updatable = false)
    private Long clientProfileId;

    @Column(name = "token_package_id", updatable = false)
    private Long tokenPackageId;

    @Column(nullable = false, updatable = false)
    private Integer tokens;

    @Column(name = "price_egp", nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal priceEgp;

    @Column(name = "unit_value_egp", nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal unitValueEgp;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Status status;

    @Column(nullable = false, length = 20, updatable = false)
    private String provider;

    @Column(name = "provider_reference", length = 100)
    private String providerReference;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;
}
