package com.example.fitlink.schedule.service;

import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.schedule.dto.NoCoachCancellationDtos.CancelledClassResponse;
import com.example.fitlink.schedule.dto.NoCoachCancellationDtos.ParticipantRefundResponse;
import com.example.fitlink.schedule.dto.NoCoachCancellationDtos.RefundAllResponse;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Admin's "Classes cancelled for no coach" (owner decision 2026-09-20;
 * phase_bl): the money of a class ClassNoCoachCancellationService cancelled,
 * and the refunds admin chooses to give.
 *
 * <h2>What a refund is</h2>
 * The existing class refund, in full: PaymentService.refundPortionOfClassPayment
 * at 100%, which reverses whatever the payment still holds out of escrow
 * (reverseSplit), and the same amount into the client's My Credit. For a late
 * cancel's kept half that is the half; for anything else the whole price.
 * The promo use was already given back when the class was cancelled; asking
 * again here changes nothing.
 *
 * <h2>Only money still in admin credit</h2>
 * A payment is refundable here while it is COMPLETED, HELD, and neither share
 * has gone out on its own. Money that left admin credit before the class was
 * cancelled (sent, or cash confirmed to the gym) is shown as PAID_OUT and left
 * to a dispute: taking it back off a coach who is no longer on the class is
 * not something this queue can do correctly.
 *
 * <h2>Exactly once</h2>
 * Every decision is made on the payment row under its lock, the same lock a
 * Send and the cancellation job take. Two presses — one place or Refund all,
 * any mix — refund once; the rest find it REFUNDED. A Send never pays it
 * (QrPayoutService refuses a class without its coach).
 */
@Service
@RequiredArgsConstructor
public class ClassNoCoachRefundService {

    public static final String HELD = "HELD";
    public static final String REFUNDED = "REFUNDED";
    public static final String PAID_OUT = "PAID_OUT";

    private static final BigDecimal FULL_REFUND = new BigDecimal("100");

    private final ClassScheduleRepository classScheduleRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final com.example.fitlink.token.service.ClientRefunds clientRefunds;
    private final PromoRedemptionService promoRedemptionService;
    private final NotificationService notificationService;
    private final AuditLog auditLog;

    /** Every class cancelled for no coach, those with something to refund first. */
    @Transactional(readOnly = true)
    public List<CancelledClassResponse> queue() {
        List<CancelledClassResponse> rows = new ArrayList<>();
        for (ClassSchedule schedule : classScheduleRepository.findCancelledForNoCoach()) {
            List<ParticipantRefundResponse> participants = new ArrayList<>();
            for (ClassRegistration reg : registrations(schedule.getId())) {
                participantRow(reg, paymentRepository.findByClassRegistrationId(reg.getId()))
                        .ifPresent(participants::add);
            }
            List<ParticipantRefundResponse> owed = participants.stream()
                    .filter(p -> !REFUNDED.equals(p.status()) && p.refundable().signum() > 0).toList();
            rows.add(new CancelledClassResponse(schedule.getId(), schedule.getClassName(),
                    schedule.getClassDate(), schedule.getStartTime(), schedule.getEndTime(),
                    schedule.getGym().getId(), schedule.getGym().getBusinessName(),
                    schedule.getCancelledNoCoachAt(), owed.size(),
                    owed.stream().map(ParticipantRefundResponse::refundable).reduce(BigDecimal.ZERO, BigDecimal::add),
                    participants));
        }
        rows.sort(Comparator.comparing((CancelledClassResponse r) -> r.refundableCount() == 0));
        return rows;
    }

    /** Refunds one place. Refused (409) when it is already refunded, paid
     *  out, or had nothing paid; 404 when its class was not cancelled for no coach. */
    @Transactional
    public ParticipantRefundResponse refundOne(Long registrationId, Long adminUserId) {
        ClassRegistration reg = classRegistrationRepository.findById(registrationId)
                .orElseThrow(() -> new ResourceNotFoundException("Class registration not found: " + registrationId));
        requireCancelledForNoCoach(reg.getClassSchedule());
        Payment payment = paymentRepository.findByClassRegistrationIdForUpdate(registrationId)
                .orElseThrow(() -> new ConflictException("Nothing was paid for this place, so there is nothing to refund."));
        if (payment.getStatus() == PaymentStatus.REFUNDED || reg.getNoCoachRefundedAt() != null) {
            throw new ConflictException("This place has already been refunded.");
        }
        if (!refundable(payment)) {
            throw new ConflictException("Nothing on this place can be refunded.");
        }
        refundLocked(reg, adminUserId);
        return participantRow(reg, Optional.of(payment)).orElseThrow();
    }

    /** Refunds every place of the class still refundable; the rest are skipped. */
    @Transactional
    public RefundAllResponse refundAll(Long classScheduleId, Long adminUserId) {
        ClassSchedule schedule = classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        requireCancelledForNoCoach(schedule);
        int count = 0;
        BigDecimal total = BigDecimal.ZERO;
        // In id order, so two Refund-all presses take the payment locks in the
        // same order and cannot deadlock.
        for (ClassRegistration reg : registrations(classScheduleId)) {
            Optional<Payment> payment = paymentRepository.findByClassRegistrationIdForUpdate(reg.getId());
            if (payment.isEmpty() || !refundable(payment.get()) || reg.getNoCoachRefundedAt() != null) continue;
            BigDecimal refunded = refundLocked(reg, adminUserId);
            if (refunded.signum() > 0) {
                count++;
                total = total.add(refunded);
            }
        }
        return new RefundAllResponse(count, total);
    }

    /** The payment row is locked by the caller and was found refundable. */
    private BigDecimal refundLocked(ClassRegistration reg, Long adminUserId) {
        ClassSchedule schedule = reg.getClassSchedule();
        BigDecimal refund = paymentService.refundPortionOfClassPayment(reg.getId(), FULL_REFUND);
        reg.setNoCoachRefundedAt(LocalDateTime.now());
        classRegistrationRepository.save(reg);
        promoRedemptionService.providerCancelled(PromoContextType.CLASS, reg.getId());
        if (refund.signum() > 0) {
            // Back the way it was paid — Tokens or My Credit (phase_bu).
            var back = clientRefunds.classPlace(reg, refund, null);
            notificationService.notify(reg.getClient().getUser().getId(), "Refund for a cancelled class",
                    back.describe() + " for \"" + schedule.getClassName() + "\" on " + schedule.getClassDate()
                            + ", cancelled because the gym had no coach for it, was added to "
                            + back.destination() + ".",
                    back.inTokens() ? "class.noCoachRefundedTokens" : "class.noCoachRefunded",
                    Map.of("amount", back.inTokens() ? String.valueOf(back.tokens()) : String.valueOf(refund),
                            "class", String.valueOf(schedule.getClassName()),
                            "date", String.valueOf(schedule.getClassDate())));
        }
        auditLog.record("class.noCoachRefund", "classScheduleId", schedule.getId(),
                "registrationId", reg.getId(), "amount", refund, "adminUserId", adminUserId);
        return refund;
    }

    /**
     * Anything still standing on the payment can come back (owner decision
     * 2026-09-20: all of it goes through admin). Where it comes from is
     * reverseSplit's business — escrow for a share still held, the coach's or
     * the gym's own credit for one already sent or handed over in cash.
     */
    private static boolean refundable(Payment p) {
        return p.getStatus() == PaymentStatus.COMPLETED && shares(p).signum() > 0;
    }

    /** Still in admin credit rather than in a party's balance. */
    private static boolean stillHeld(Payment p) {
        return p.getSettlementStatus() == SettlementStatus.HELD
                && p.getCoachReleasedAt() == null
                && p.getGymReleasedAt() == null;
    }

    /** What the two sides hold between them — what a full refund gives back. */
    private static BigDecimal shares(Payment p) {
        return nz(p.getCoachPayoutAmount()).add(nz(p.getGymPayoutAmount()));
    }

    /**
     * A place is shown when it has money on it that concerns this queue:
     * held, refunded here, or paid out before the cancellation — the last two
     * both refundable.
     * A place with no payment, or refunded some other way (an early client
     * cancel), is not shown.
     */
    private static Optional<ParticipantRefundResponse> participantRow(ClassRegistration reg, Optional<Payment> payment) {
        if (payment.isEmpty()) return Optional.empty();
        Payment p = payment.get();
        String status;
        if (reg.getNoCoachRefundedAt() != null) status = REFUNDED;
        else if (refundable(p)) status = stillHeld(p) ? HELD : PAID_OUT;
        else if (p.getStatus() == PaymentStatus.COMPLETED) status = PAID_OUT;
        else return Optional.empty();
        return Optional.of(new ParticipantRefundResponse(reg.getId(), p.getId(), reg.getClient().getId(),
                reg.getClient().getUser().getFullName(), reg.getPaymentMethod().name(), nz(p.getAmount()),
                REFUNDED.equals(status) ? BigDecimal.ZERO : shares(p), status, reg.getNoCoachRefundedAt()));
    }

    private List<ClassRegistration> registrations(Long classScheduleId) {
        return classRegistrationRepository.findByClassScheduleId(classScheduleId).stream()
                .sorted(Comparator.comparing(ClassRegistration::getId)).toList();
    }

    private static void requireCancelledForNoCoach(ClassSchedule schedule) {
        if (schedule.getCancelledNoCoachAt() == null) {
            throw new ResourceNotFoundException("This class was not cancelled for having no coach.");
        }
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
