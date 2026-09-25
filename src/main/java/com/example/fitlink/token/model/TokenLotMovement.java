package com.example.fitlink.token.model;

import jakarta.persistence.*;
import lombok.*;

/** How many Tokens one ledger row took from (−) or put back into (+) one lot.
 *  Append-only, like the ledger. */
@Entity
@Table(name = "token_lot_movements")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TokenLotMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private Long transactionId;

    @Column(name = "lot_id", nullable = false, updatable = false)
    private Long lotId;

    @Column(nullable = false, updatable = false)
    private Integer units;
}
