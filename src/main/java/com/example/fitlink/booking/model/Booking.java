package com.example.fitlink.booking.model;

import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "bookings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "availability_slot_id", nullable = false, unique = true)
    private AvailabilitySlot availabilitySlot;

    @Enumerated(EnumType.STRING)
    @Column(name = "session_type", nullable = false, length = 20)
    private SessionType sessionType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private BookingStatus status = BookingStatus.CONFIRMED;

    @Column(name = "scheduled_start", nullable = false)
    private LocalDateTime scheduledStart;

    @Column(name = "scheduled_end", nullable = false)
    private LocalDateTime scheduledEnd;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(name = "google_calendar_event_id", length = 255)
    private String googleCalendarEventId;

    /** Who completed the session: "COACH" (manual) or "SYSTEM" (auto-completed
     *  once the 30-minute grace period after scheduledEnd has passed without
     *  the coach marking it). Clients can no longer self-complete. Null until
     *  completed. */
    @Column(name = "completed_by", length = 10)
    private String completedBy;

    /** US-16a — null means a regular paid booking; non-null means this
     *  booking was paid for via a package (skips Payment creation entirely,
     *  the ClientPackage purchase record is the payment record). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_package_id")
    private ClientPackage clientPackage;

    /** Set when the client booked a gym-generated slot via "Random" instead
     *  of picking a specific coach — the gym still needs to confirm it. */
    @Column(name = "coach_assignment_pending", nullable = false)
    @Builder.Default
    private Boolean coachAssignmentPending = false;

    /** How this session was funded — decides what a cancellation returns.
     *  Null on bookings taken before this was recorded. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 12)
    private BookingPaymentMethod paymentMethod;

    /**
     * Whether the money for this session has actually landed.
     *
     * VISA/CREDIT/PACKAGE/MEMBERSHIP settle the moment the booking is made, so
     * they are CONFIRMED immediately. CASH starts PENDING and only counts once
     * the coach — or the gym, for a gym-affiliated coach — confirms they were
     * handed the money in person.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_confirmation_status", nullable = false, length = 10)
    @Builder.Default
    private PaymentConfirmationStatus paymentConfirmationStatus =
            PaymentConfirmationStatus.CONFIRMED;

    /** Set once the 4-hour reminder has gone out, so a restart or a delayed
     *  scheduler run can't send it twice. */
    @Column(name = "reminder_sent_at")
    private LocalDateTime reminderSentAt;

    /** null means a regular paid booking; non-null means the client used an
     *  active gym membership to cover this in-person session for free
     *  (capped at one such booking per day — see BookingServiceImpl). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_membership_id")
    private ClientMembership clientMembership;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
