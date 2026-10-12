package com.example.fitlink.pkg.model;

import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.model.PaymentMethod;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** US-16a — a client's purchased instance of a CoachPackage. sessionsRemaining
 *  is set (and decremented when a code is scanned — not at booking or completion) only for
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

    /** Puts back one session a scan took that the client never got the benefit of. No-op
     *  for a time-based package. Capped at what was bought: consumeSessionIfApplicable
     *  clamps at zero, so on an already-empty package its decrement is a no-op while this
     *  +1 is not — without the cap the pair would mint a session out of nothing. */
    public void returnOneSession() {
        if (sessionsRemaining == null) return;
        Integer bought = coachPackage == null ? null : coachPackage.getSessionCount();
        sessionsRemaining = Math.min(bought != null ? bought : Integer.MAX_VALUE, sessionsRemaining + 1);
    }

    /** Whether a session on {@code sessionDate} falls inside this package. Expiry is
     *  stored as midnight opening the expiry date, and that date is already outside
     *  the package (owner rule 2026-10-12: no package credit on the day it expires),
     *  so the last usable day is the one before. Compared by date, so an expiry at
     *  any other time of day still closes its whole date. No expiry = any date. */
    public boolean coversSessionOn(LocalDate sessionDate) {
        return expiresAt == null || sessionDate.isBefore(expiresAt.toLocalDate());
    }
}
