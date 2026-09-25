package com.example.fitlink.payment.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One admin payout action (phase_bt): a hold, a hold released, a send to a
 * coach or gym, or a send back to the client. Append-only — the database
 * refuses UPDATE and DELETE — so the history PAYMENT RECEIVED → ELIGIBLE → HELD
 * → RELEASED → PROCESSING → SENT (or FAILED) is never rewritten.
 *
 * <p>A send is an attempt: PROCESSING is committed on its own before money
 * moves; SENT is written with the money, FAILED on its own after the money
 * rolled back. A PROCESSING with no outcome is read as FAILED once stale.
 *
 * <p>A send is also a ledger row (financial_transactions); this row points at
 * it by {@code payoutReference}. A hold moves no money and is only here.
 *
 * <p>Ids rather than associations, like the ledger, and no foreign keys: it is
 * a record of what happened, read back flat.
 */
@Entity
@Table(name = "payout_events")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayoutEvent {

    public enum Action { HOLD, RELEASE_HOLD, SEND_TO_COACH, SEND_TO_GYM, SEND_TO_CLIENT }

    public enum Recipient { CLIENT, COACH, GYM }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private Action action;

    /** A coach/gym send made before the source reached its normal payout stage
     *  (a booking or class place not yet COMPLETED): admin's timing override. */
    @Column(name = "override_payout", nullable = false, updatable = false)
    private boolean overridePayout;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 12, updatable = false)
    private FinancialSourceType sourceType;

    /** The booking, class registration, client package or client membership. */
    @Column(name = "source_id", updatable = false)
    private Long sourceId;

    @Column(name = "payment_id", updatable = false)
    private Long paymentId;

    @Column(name = "client_membership_id", updatable = false)
    private Long clientMembershipId;

    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_type", nullable = false, length = 10, updatable = false)
    private Recipient recipientType;

    @Column(name = "client_profile_id", updatable = false)
    private Long clientProfileId;

    @Column(name = "coach_profile_id", updatable = false)
    private Long coachProfileId;

    @Column(name = "gym_id", updatable = false)
    private Long gymId;

    @Column(nullable = false, precision = 10, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(name = "previous_state", length = 20, updatable = false)
    private String previousState;

    @Column(name = "new_state", length = 20, updatable = false)
    private String newState;

    /** The booking's / class place's lifecycle, or the package's / membership's
     *  ACTIVE / EXPIRED, when the action was taken. */
    @Column(name = "source_status", length = 20, updatable = false)
    private String sourceStatus;

    @Column(length = 500, updatable = false)
    private String reason;

    /** Why a send FAILED — nothing moved. Admin's own reason stays in {@code reason}. */
    @Column(name = "failure_reason", length = 500, updatable = false)
    private String failureReason;

    @Column(name = "admin_user_id", updatable = false)
    private Long adminUserId;

    @Column(name = "payment_reference", length = 100, updatable = false)
    private String paymentReference;

    /** The ledger row's reference (PO-… / RF-…) for a send; null for a hold. */
    @Column(name = "payout_reference", length = 40, updatable = false)
    private String payoutReference;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
