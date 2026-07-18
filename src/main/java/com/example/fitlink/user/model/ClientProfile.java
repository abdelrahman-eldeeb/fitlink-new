package com.example.fitlink.user.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Client-specific profile data (US-02). One-to-one with User where role = CLIENT.
 * No admin approval needed - clients are active immediately (US-01a).
 *
 * Why a separate table instead of just adding "gender" to User? Because
 * not every field belongs to every role - a coach doesn't need "gender" on
 * their profile, and a client doesn't need "bio". Splitting by role keeps
 * each table only holding fields that actually apply to it.
 */
@Entity
@Table(name = "client_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // @OneToOne + unique=true on the join column is what enforces "exactly
    // one ClientProfile per User" at the database level (see
    // uq_client_profiles_user in the schema).
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(length = 10)
    private String gender;

    /** Balance from resolved disputes where the client redeemed a refund to credit. */
    @Column(name = "credit_balance", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal creditBalance = BigDecimal.ZERO;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
