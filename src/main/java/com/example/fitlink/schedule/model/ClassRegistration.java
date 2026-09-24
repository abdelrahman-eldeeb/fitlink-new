package com.example.fitlink.schedule.model;

import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A client's registration to a specific ClassSchedule (US-08). Creating a
 * row here is what decrements ClassSchedule.availableSlots.
 */
@Entity
@Table(name = "class_registrations")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClassRegistration {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_schedule_id", nullable = false)
    private ClassSchedule classSchedule;

    /** The FitLink client. Null exactly when {@link #bookingSource} is
     *  EXTERNAL (phase_bq, chk_class_reg_source_shape). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id")
    private ClientProfile client;

    /** FITLINK, or EXTERNAL: an attendee the gym booked directly, holding one
     *  place and nothing else. See {@link com.example.fitlink.booking.model.BookingSource}. */
    @Enumerated(EnumType.STRING)
    @Column(name = "booking_source", nullable = false, length = 10)
    @Builder.Default
    private com.example.fitlink.booking.model.BookingSource bookingSource =
            com.example.fitlink.booking.model.BookingSource.FITLINK;

    /** What the gym typed for an external attendee; null on a FitLink place. */
    @Column(name = "external_client_name", length = 100)
    private String externalClientName;

    @Column(name = "external_client_phone", length = 20)
    private String externalClientPhone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private RegistrationStatus status = RegistrationStatus.REGISTERED;

    /** How the client paid for the class. CASH needs the gym to confirm it
     *  arrived before the registration counts as paid. Null only on an
     *  external place, which FitLink took no payment for. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 10)
    @Builder.Default
    private ClassPaymentMethod paymentMethod = ClassPaymentMethod.VISA;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_confirmation_status", nullable = false, length = 20)
    @Builder.Default
    private PaymentConfirmationStatus paymentConfirmationStatus =
            PaymentConfirmationStatus.CONFIRMED;

    /** Set only when paymentMethod is MEMBERSHIP — the membership that covered
     *  this place. The DB keeps the two in step (chk_class_reg_membership_shape). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_membership_id")
    private ClientMembership clientMembership;

    /**
     * What this client owes for this place — the class price after any promo,
     * or zero when a membership covered it.
     *
     * Distinct from ClassSchedule.priceEgp, which is what the class lists at:
     * a discount belongs to the one registration that used the code, not to
     * everyone who books afterwards. Null on rows taken before this was
     * recorded; readers fall back to the schedule price for those.
     */
    @Column(name = "price_egp", precision = 10, scale = 2)
    private BigDecimal priceEgp;

    /** Admin refunded this place from "Classes cancelled for no coach"
     *  (phase_bl, ClassNoCoachRefundService). */
    @Column(name = "no_coach_refunded_at")
    private LocalDateTime noCoachRefundedAt;

    /** When the place's QR was scanned — what makes a live place ATTENDED
     *  (BookingLifecycleStatus). Also set by an admin correcting a failed scan. */
    @Column(name = "attended_at")
    private LocalDateTime attendedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    /** "COACH", "GYM" (a class with no coach), "ADMIN", or "SYSTEM" for places
     *  completed before phase_bp. */
    @Column(name = "completed_by", length = 10)
    private String completedBy;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    /** "CLIENT" | "GYM" | "ADMIN" | "SYSTEM" — null before phase_bp. */
    @Column(name = "cancelled_by", length = 10)
    private String cancelledBy;

    @Column(name = "no_show_at")
    private LocalDateTime noShowAt;

    /** Admin's manual refund of a CANCELLED or NO_SHOW place. Once only. */
    @Column(name = "admin_refunded_at")
    private LocalDateTime adminRefundedAt;

    @Column(name = "admin_refund_amount", precision = 10, scale = 2)
    private BigDecimal adminRefundAmount;

    @CreationTimestamp
    @Column(name = "registered_at", updatable = false)
    private LocalDateTime registeredAt;

    public boolean isExternal() {
        return bookingSource == com.example.fitlink.booking.model.BookingSource.EXTERNAL;
    }

    /** Who holds the place: the FitLink client's name, or the name the gym
     *  typed for an external attendee. */
    public String holderName() {
        return isExternal() ? externalClientName : client.getUser().getFullName();
    }
}
