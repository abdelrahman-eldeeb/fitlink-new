package com.example.fitlink.pkg.model;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** US-16b — created (pending) when a client cancels a package-paid booking
 *  within the penalty window; the coach then decides whether to RETURN the
 *  session credit to the client's package or let it be CONSUME(d). This is
 *  the package-booking equivalent of an automatic penalty charge — the two
 *  are mutually exclusive per booking. */
@Entity
@Table(name = "package_cancellation_decisions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PackageCancellationDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false, unique = true)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_package_id", nullable = false)
    private ClientPackage clientPackage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private CancellationDecision decision;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    public enum CancellationDecision { RETURN, CONSUME }
}
