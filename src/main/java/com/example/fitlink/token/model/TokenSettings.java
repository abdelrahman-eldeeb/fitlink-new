package com.example.fitlink.token.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * The one row of Token configuration (phase_bu): what a Token is worth in EGP
 * <em>today</em>. A purchase or an admin grant locks this value into its lot, so
 * changing it never changes what Tokens already sold are worth.
 */
@Entity
@Table(name = "token_settings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TokenSettings {

    public static final short SINGLETON_ID = 1;

    @Id
    private Short id;

    @Column(name = "token_value_egp", nullable = false, precision = 10, scale = 2)
    private BigDecimal tokenValueEgp;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;
}
