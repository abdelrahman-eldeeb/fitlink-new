package com.example.fitlink.token.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * A client's Token balance (phase_bu). Read-only as an entity: the balance only
 * moves through {@link com.example.fitlink.token.repository.TokenWalletRepository#move},
 * a conditional UPDATE that can never take it below zero, under the row lock
 * every Token movement takes first ({@code lockBalance}).
 */
@Entity
@Table(name = "token_wallets")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class TokenWallet {

    @Id
    @Column(name = "client_profile_id")
    private Long clientProfileId;

    @Column(nullable = false, insertable = false, updatable = false)
    private Integer balance;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime updatedAt;
}
