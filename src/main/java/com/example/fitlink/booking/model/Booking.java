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

    /** The FitLink client. Null exactly when {@link #bookingSource} is
     *  EXTERNAL — there is no account behind an external booking, and none is
     *  made (phase_bq, chk_bookings_source_shape). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id")
    private ClientProfile client;

    /** FITLINK, or EXTERNAL: a person the coach booked directly, holding one
     *  seat and nothing else. See {@link BookingSource}. */
    @Enumerated(EnumType.STRING)
    @Column(name = "booking_source", nullable = false, length = 10)
    @Builder.Default
    private BookingSource bookingSource = BookingSource.FITLINK;

    /** What the coach typed for an external booking; null on a FitLink one. */
    @Column(name = "external_client_name", length = 100)
    private String externalClientName;

    @Column(name = "external_client_phone", length = 20)
    private String externalClientPhone;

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

    /** Who completed the session: "COACH", or "ADMIN" correcting it by hand.
     *  "SYSTEM" only on bookings the removed end-time auto-completion finished
     *  before phase_bo — a session's end no longer completes it. Null until
     *  completed. */
    @Column(name = "completed_by", length = 10)
    private String completedBy;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    /** When the booking's own QR was scanned — what makes a live booking
     *  ATTENDED (BookingLifecycleStatus). Also set by an admin correcting a
     *  scan that failed. Null until then. */
    @Column(name = "attended_at")
    private LocalDateTime attendedAt;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    /** "CLIENT" | "COACH" | "ADMIN" | "SYSTEM" — null on cancellations from
     *  before phase_bo. Only an ADMIN cancellation can be undone by an admin:
     *  the others already moved money by their own rules. */
    @Column(name = "cancelled_by", length = 10)
    private String cancelledBy;

    @Column(name = "no_show_at")
    private LocalDateTime noShowAt;

    /** A no-show on a package booking whose code was never scanned takes the
     *  session it had reserved; true says this booking did, so a refund or a
     *  correction gives exactly that one back. */
    @Column(name = "package_session_forfeited", nullable = false)
    @Builder.Default
    private Boolean packageSessionForfeited = false;

    /** When a session-count package lost the session this booking used —
     *  at the coach's completion of a scanned session (phase_bs, owner brief
     *  2026-09-25). Null while nothing was taken; cleared when it is handed
     *  back. Set only by BookingRepository.claimPackageSession. */
    @Column(name = "package_session_used_at")
    private LocalDateTime packageSessionUsedAt;

    /** Admin's manual refund of a CANCELLED or NO_SHOW booking (owner decision
     *  2026-09-23: neither refunds by itself). Once only. */
    @Column(name = "admin_refunded_at")
    private LocalDateTime adminRefundedAt;

    @Column(name = "admin_refund_amount", precision = 10, scale = 2)
    private BigDecimal adminRefundAmount;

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
    @Column(name = "payment_confirmation_status", nullable = false, length = 20)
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

    public boolean isExternal() {
        return bookingSource == BookingSource.EXTERNAL;
    }

    /** Who holds the seat, as a roster shows it: the FitLink client's name, or
     *  the name the coach typed for an external booking. */
    public String holderName() {
        return isExternal() ? externalClientName : client.getUser().getFullName();
    }
}
