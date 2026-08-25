package com.example.fitlink.platform.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * The platform's own balance — admin's My Credit, and the holding account card
 * money sits in between being charged and being earned.
 *
 * <p>A client pays by card the moment they book. The coach has not run the
 * session yet, so the money is not theirs yet either; it lands here and stays
 * until the QR credential for that transaction is scanned, which is the
 * provider and client jointly saying the thing happened. Only then does it move
 * to whoever earned it, on exactly the split the payment already recorded.
 *
 * <p>One row, id 1, enforced by a CHECK in the schema. This is an account, not
 * a table of accounts, and modelling it as a table of one keeps the balance a
 * single durable number rather than something recomputed from a sum every time
 * it is read — the same reason the three other balances are columns.
 */
@Entity
@Table(name = "platform_account")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PlatformAccount {

    /** Always 1. */
    public static final short SINGLETON_ID = 1;

    @Id
    private Short id;

    @Column(name = "credit_balance", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal creditBalance = BigDecimal.ZERO;

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private LocalDateTime updatedAt = LocalDateTime.now();
}
