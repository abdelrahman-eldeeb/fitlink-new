package com.example.fitlink.booking.model;

import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * One admin change to a booking — a status set by hand, or a manual refund —
 * kept so the admin booking screen can show what happened and who did it. The
 * same event also goes to the audit log; this is the part the screen can read.
 */
@Entity
@Table(name = "booking_status_changes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BookingStatusChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Exactly one of booking / classRegistration is set (phase_bp). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_registration_id")
    private com.example.fitlink.schedule.model.ClassRegistration classRegistration;

    /** A {@link BookingLifecycleStatus} name. */
    @Column(name = "from_status", nullable = false, length = 12)
    private String fromStatus;

    /** A {@link BookingLifecycleStatus} name, or "REFUNDED" for a manual refund. */
    @Column(name = "to_status", nullable = false, length = 12)
    private String toStatus;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_user_id")
    private User actor;

    @Column(length = 500)
    private String reason;

    @CreationTimestamp
    @Column(name = "changed_at", nullable = false, updatable = false)
    private LocalDateTime changedAt;
}
