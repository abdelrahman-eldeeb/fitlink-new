package com.example.fitlink.pkg.model;

import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.model.PaymentMethod;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** US-16a — a client's purchased instance of a CoachPackage. sessionsRemaining
 *  is set (and decremented at completion time, not booking time) only for
 *  SESSION_COUNT packages; expiresAt only for TIME_BASED ones. */
@Entity
@Table(name = "client_packages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientPackage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_package_id", nullable = false)
    private CoachPackage coachPackage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Column(name = "sessions_remaining")
    private Integer sessionsRemaining;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @CreationTimestamp
    @Column(name = "purchased_at", updatable = false)
    private LocalDateTime purchasedAt;

    @Column(name = "price_paid", nullable = false, precision = 10, scale = 2)
    private BigDecimal pricePaid;

    /** Set when the client bought a gym-use package via "Random" instead of
     *  picking a specific coach — the gym still needs to confirm/assign one. */
    @Column(name = "coach_assignment_pending", nullable = false)
    @Builder.Default
    private Boolean coachAssignmentPending = false;

    /** How this purchase was paid for — CASH is settled with the coach/gym. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 10)
    private PaymentMethod paymentMethod;

    /** A CASH purchase is unusable until the coach/gym confirms the money
     *  arrived; VISA is CONFIRMED on creation. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_confirmation_status", nullable = false, length = 10)
    @Builder.Default
    private PaymentConfirmationStatus paymentConfirmationStatus = PaymentConfirmationStatus.CONFIRMED;
}
