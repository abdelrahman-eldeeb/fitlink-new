package com.example.fitlink.payment.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.booking.service.SlotCapacityService;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.loyalty.service.LoyaltyPointsService;
import com.example.fitlink.penalty.service.PenaltyService;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.schedule.service.ClassRegistrationServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Cash owed for a session or a class, and the decision on whether it arrived.
 *
 * Packages and memberships already had this (phases K and L). Sessions and
 * classes did not: a client could pick "cash", get a confirmed booking, and
 * never pay. Both now start PENDING and only count once the person who took
 * the money says so.
 *
 * Who decides: a coach settles their own sessions, and a gym settles both its
 * classes and the sessions of the coaches affiliated to it — the same split the
 * package flow uses, because the cash physically arrives at the gym desk.
 *
 * Rejecting is not just a flag: the seat has to come back. An unpaid booking
 * that stayed CONFIRMED would hold capacity nobody paid for.
 */
@Service
@RequiredArgsConstructor
public class CashPaymentService {

    private final BookingRepository bookingRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClassScheduleRepository classScheduleRepository;
    private final SlotCapacityService slotCapacityService;
    private final NotificationService notificationService;
    private final PenaltyService penaltyService;
    private final LoyaltyPointsService loyaltyPointsService;
    private final PaymentService paymentService;
    private final com.example.fitlink.promo.service.PromoRedemptionService promoRedemptionService;

    /**
     * How long after a session or class ends the money can still be declared
     * unpaid.
     *
     * The window opens at the end, not the start: whoever takes the cash can
     * only know it never arrived once the client has been and gone. It closes an
     * hour later so a client isn't left indefinitely exposed to a charge, and
     * anything still undecided at that point is auto-confirmed — silence means
     * the money turned up.
     */
    public static final int UNPAID_WINDOW_HOURS = 1;

    // ── listing ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<PendingCashPaymentResponse> listPendingSessionsForCoach(Long coachProfileId) {
        return bookingRepository.findPendingPaymentByCoachId(coachProfileId)
                .stream().map(CashPaymentService::toSessionResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<PendingCashPaymentResponse> listPendingSessionsForGym(Long gymId) {
        return bookingRepository.findPendingPaymentByGymId(gymId)
                .stream().map(CashPaymentService::toSessionResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<PendingCashPaymentResponse> listPendingClassesForGym(Long gymId) {
        return classRegistrationRepository.findPendingPaymentByGymId(gymId)
                .stream().map(CashPaymentService::toClassResponse).toList();
    }

    // ── session decisions ────────────────────────────────────────────────────

    @Transactional
    public PendingCashPaymentResponse confirmSession(Long bookingId) {
        Booking b = requirePendingBooking(bookingId);
        b.setPaymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED);
        bookingRepository.save(b);
        // The cash is in hand now, so this is the moment it becomes the coach's
        // earnings and the gym's share of them. A rejected one never gets here:
        // that money is recovered as a penalty instead.
        paymentService.recordSessionPayment(b);
        awardPointsIfEarned(b);
        notificationService.notify(b.getClient().getUser().getId(), "Payment confirmed",
                "Your cash payment for the session on "
                        + b.getAvailabilitySlot().getSlotDate() + " was confirmed.",
                "cash.sessionConfirmed", java.util.Map.of("date", String.valueOf(b.getAvailabilitySlot().getSlotDate())));
        return toSessionResponse(b);
    }

    @Transactional
    public PendingCashPaymentResponse rejectSession(Long bookingId) {
        Booking b = requirePendingBooking(bookingId);
        requireUnpaidWindow(b.getScheduledEnd(), "session");
        b.setPaymentConfirmationStatus(PaymentConfirmationStatus.REJECTED);
        // The seat goes back: money never came, so the booking never stood.
        b.setStatus(BookingStatus.CANCELLED);
        b.setCancelledAt(LocalDateTime.now());
        b.setCancelledBy("SYSTEM");
        bookingRepository.save(b);
        bookingRepository.flush();
        // The client's doing: a promo use on it stays spent.
        promoRedemptionService.cancelledUnpaid(
                com.example.fitlink.promo.model.PromoContextType.BOOKING, b.getId());
        slotCapacityService.refreshFullFlag(b.getAvailabilitySlot());

        // The slot was held and the coach's time was blocked out, so the debt
        // doesn't disappear with the booking — the client is charged the full
        // amount they never handed over, and the coach is made whole.
        penaltyService.chargeForUnpaidCashSession(b);

        notificationService.notify(b.getClient().getUser().getId(), "Session cancelled",
                "Your cash payment for the session on " + b.getAvailabilitySlot().getSlotDate()
                        + " wasn't confirmed, so the booking was cancelled.",
                "cash.sessionCancelled", java.util.Map.of("date", String.valueOf(b.getAvailabilitySlot().getSlotDate())));
        return toSessionResponse(b);
    }

    // ── class decisions ──────────────────────────────────────────────────────

    @Transactional
    public PendingCashPaymentResponse confirmClass(Long registrationId) {
        ClassRegistration r = requirePendingRegistration(registrationId);
        r.setPaymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED);
        classRegistrationRepository.save(r);
        // The cash is in hand, so this is the moment the place becomes revenue
        // and the coach's share of it becomes real.
        paymentService.recordClassPayment(r);
        awardPointsIfEarned(r);
        notificationService.notify(r.getClient().getUser().getId(), "Payment confirmed",
                "Your cash payment for \"" + r.getClassSchedule().getClassName()
                        + "\" was confirmed.",
                "cash.classConfirmed", java.util.Map.of("class", String.valueOf(r.getClassSchedule().getClassName())));
        return toClassResponse(r);
    }

    @Transactional
    public PendingCashPaymentResponse rejectClass(Long registrationId) {
        ClassRegistration r = requirePendingRegistration(registrationId);
        requireUnpaidWindow(classEnd(r.getClassSchedule()), "class");
        r.setPaymentConfirmationStatus(PaymentConfirmationStatus.REJECTED);
        r.setStatus(RegistrationStatus.CANCELLED);
        r.setCancelledAt(LocalDateTime.now());
        r.setCancelledBy("SYSTEM");
        classRegistrationRepository.save(r);
        // Spent, and closed, so a later re-taking of this same registration row
        // starts with no open redemption of its own.
        promoRedemptionService.cancelledUnpaid(
                com.example.fitlink.promo.model.PromoContextType.CLASS, r.getId());

        // Hand the place back to the class, the same way a cancellation does.
        ClassSchedule schedule = r.getClassSchedule();
        schedule.setAvailableSlots(
                Math.min(schedule.getTotalSlots(), schedule.getAvailableSlots() + 1));
        classScheduleRepository.save(schedule);

        // Same as a session: the place was held on the promise of cash, so the
        // unpaid amount is charged in full and credited to the gym.
        penaltyService.chargeForUnpaidCashClass(r);

        notificationService.notify(r.getClient().getUser().getId(), "Registration cancelled",
                "Your cash payment for \"" + schedule.getClassName()
                        + "\" wasn't confirmed, so your place was released.",
                "cash.classCancelled", java.util.Map.of("class", String.valueOf(schedule.getClassName())));
        return toClassResponse(r);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /**
     * Marking something unpaid is only possible in the window after it ends.
     * Before the end nobody can know, and after the window it has already been
     * auto-confirmed.
     */
    private void requireUnpaidWindow(LocalDateTime endsAt, String noun) {
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(endsAt)) {
            throw new ConflictException(
                    "You can only mark this unpaid once the " + noun + " has finished.");
        }
        if (now.isAfter(endsAt.plusHours(UNPAID_WINDOW_HOURS))) {
            throw new ConflictException(
                    "The " + UNPAID_WINDOW_HOURS + "-hour window to mark this unpaid has closed.");
        }
    }

    /**
     * Points used to be reconciled here, because a cash session was still
     * PENDING when it completed and so missed the award. Nothing needs
     * reconciling now: points settle on the QR scan, and for cash the QR scan
     * IS this confirmation — one event, one payout, no catching up afterwards.
     *
     * <p>Kept as no-ops rather than deleted at the call sites so the manual
     * confirm/reject buttons, the auto-confirm sweep and the scan path all still
     * read the same, and so there is one place to look when asking why
     * confirming cash does not award anything by itself.
     */
    private void awardPointsIfEarned(Booking b) {
        // Intentionally empty — see the note above. QrSettlementService awards.
    }

    private void awardPointsIfEarned(ClassRegistration r) {
        // Intentionally empty — see the note above. QrSettlementService awards.
    }

    static LocalDateTime classEnd(ClassSchedule s) {
        return LocalDateTime.of(s.getClassDate(), s.getEndTime());
    }

    /**
     * Auto-confirms anything left undecided past its window. Run on a schedule:
     * without it a pending cash payment would sit forever, and the client would
     * never know whether they were about to be charged.
     */
    @Transactional
    public int autoConfirmExpired() {
        LocalDateTime now = LocalDateTime.now();
        int confirmed = 0;

        for (Booking b : bookingRepository.findAllPendingPayment()) {
            if (b.getScheduledEnd() == null) continue;
            if (now.isAfter(b.getScheduledEnd().plusHours(UNPAID_WINDOW_HOURS))) {
                b.setPaymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED);
                bookingRepository.save(b);
                // Silence meant the money turned up, so it counts as earnings
                // exactly as a hand-confirmed one does.
                paymentService.recordSessionPayment(b);
                awardPointsIfEarned(b);
                confirmed++;
            }
        }

        for (ClassRegistration r : classRegistrationRepository.findAllPendingPayment()) {
            if (now.isAfter(classEnd(r.getClassSchedule()).plusHours(UNPAID_WINDOW_HOURS))) {
                r.setPaymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED);
                classRegistrationRepository.save(r);
                // Silence meant the money turned up, so it counts and splits
                // exactly as a hand-confirmed place does.
                paymentService.recordClassPayment(r);
                awardPointsIfEarned(r);
                confirmed++;
            }
        }
        return confirmed;
    }

    /** Both decisions are one-shot — a settled payment can't be flipped later. */
    private Booking requirePendingBooking(Long bookingId) {
        Booking b = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        if (b.isExternal()) {
            throw new ConflictException("An external booking isn't paid through FitLink, so there is no cash to settle.");
        }
        if (b.getPaymentConfirmationStatus() != PaymentConfirmationStatus.PENDING) {
            throw new ConflictException("This payment has already been settled.");
        }
        // Cancelled or no-show: the session is over as far as money goes, and
        // rejecting would also overwrite a NO_SHOW with CANCELLED.
        if (b.getStatus() != BookingStatus.CONFIRMED && b.getStatus() != BookingStatus.COMPLETED) {
            throw new ConflictException("This booking is no longer active, so there is no cash to settle.");
        }
        return b;
    }

    private ClassRegistration requirePendingRegistration(Long registrationId) {
        ClassRegistration r = classRegistrationRepository.findById(registrationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Class registration not found: " + registrationId));
        if (r.isExternal()) {
            throw new ConflictException("An external place isn't paid through FitLink, so there is no cash to settle.");
        }
        if (r.getPaymentConfirmationStatus() != PaymentConfirmationStatus.PENDING) {
            throw new ConflictException("This payment has already been settled.");
        }
        if (r.getStatus() != RegistrationStatus.REGISTERED && r.getStatus() != RegistrationStatus.COMPLETED) {
            throw new ConflictException("This class place is no longer active, so there is no cash to settle.");
        }
        return r;
    }

    private static PendingCashPaymentResponse toSessionResponse(Booking b) {
        return new PendingCashPaymentResponse(
                "SESSION",
                b.getId(),
                b.getClient().getUser().getFullName(),
                "Session with " + b.getAvailabilitySlot().getCoach().getUser().getFullName(),
                b.getAvailabilitySlot().getSlotDate().toString(),
                b.getAvailabilitySlot().getStartTime().toString(),
                b.getAvailabilitySlot().getEndTime().toString(),
                b.getPrice() == null ? BigDecimal.ZERO : b.getPrice(),
                b.getPaymentConfirmationStatus().name());
    }

    private static PendingCashPaymentResponse toClassResponse(ClassRegistration r) {
        ClassSchedule s = r.getClassSchedule();
        return new PendingCashPaymentResponse(
                "CLASS",
                r.getId(),
                r.getClient().getUser().getFullName(),
                s.getClassName(),
                s.getClassDate().toString(),
                s.getStartTime().toString(),
                s.getEndTime().toString(),
                // What this client owes, not what the class lists at — a promo
                // code applies to the cash they hand over at the desk.
                ClassRegistrationServiceImpl.amountDue(r),
                r.getPaymentConfirmationStatus().name());
    }
}
