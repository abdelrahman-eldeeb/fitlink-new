package com.example.fitlink.token.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One movement of Tokens, with the balance before and after (phase_bu).
 * Append-only: the database refuses UPDATE and DELETE.
 *
 * <p>A PAYMENT row is the whole record of what a Token purchase cost: how many
 * Tokens ({@code amount}), what they paid for in EGP ({@code egpAmount}) and,
 * through its lot movements, which Tokens. Refunds of that purchase are REFUND
 * rows with the same reference, and are worked out from it.
 */
@Entity
@Table(name = "token_transactions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TokenTransaction {

    public enum Type { PURCHASE, PAYMENT, REFUND, ADMIN_CREDIT, ADMIN_DEBIT, ADJUSTMENT }

    /** What a PAYMENT or REFUND was for. */
    public enum ReferenceType { BOOKING, CLASS_REGISTRATION, CLIENT_PACKAGE, CLIENT_MEMBERSHIP, TOKEN_PURCHASE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "client_profile_id", nullable = false, updatable = false)
    private Long clientProfileId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 14, updatable = false)
    private Type type;

    /** Signed: + into the wallet, − out of it. */
    @Column(nullable = false, updatable = false)
    private Integer amount;

    @Column(name = "balance_before", nullable = false, updatable = false)
    private Integer balanceBefore;

    @Column(name = "balance_after", nullable = false, updatable = false)
    private Integer balanceAfter;

    /** The EGP this movement stands for: the price paid, the part refunded, or
     *  what a card purchase cost. */
    @Column(name = "egp_amount", updatable = false, precision = 10, scale = 2)
    private BigDecimal egpAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "reference_type", length = 20, updatable = false)
    private ReferenceType referenceType;

    @Column(name = "reference_id", updatable = false)
    private Long referenceId;

    @Column(name = "payment_id", updatable = false)
    private Long paymentId;

    @Column(name = "client_membership_id", updatable = false)
    private Long clientMembershipId;

    @Column(name = "token_purchase_id", updatable = false)
    private Long tokenPurchaseId;

    @Column(length = 500, updatable = false)
    private String description;

    /** The admin behind an ADMIN_CREDIT / ADMIN_DEBIT; null for the client's
     *  own purchases and for system refunds. */
    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
