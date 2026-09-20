package com.example.fitlink.schedule.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.util.CancellationWindow;
import com.example.fitlink.common.util.SuspensionGate;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.schedule.model.ClassPaymentMethod;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.loyalty.service.LoyaltyPointsService;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.penalty.service.PenaltyService;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

/**
 * US-08 - the real-time slot counter logic. register() and cancel() are
 * mirror images of each other: one decrements availableSlots and marks a
 * row REGISTERED, the other increments it back and flips the row to
 * CANCELLED. Both are @Transactional because they touch two tables
 * (ClassSchedule's counter AND ClassRegistration's row) that must stay in
 * sync - if one save failed, we'd end up with a wrong slot count.
 *
 * There is at most ONE live (not CANCELLED) ClassRegistration row per
 * (class, client) pair - enforced by a partial unique index (phase_ba). A
 * cancelled place is never reused: a client who takes the class again gets a
 * new row, so the new place has its own payment, QR code and promo use, and
 * cancelling it refunds that payment and nothing of the old one. Reusing the
 * cancelled row is what used to record no payment for the second place.
 */
@Service
@RequiredArgsConstructor
public class ClassRegistrationServiceImpl implements ClassRegistrationService {

    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClassScheduleRepository classScheduleRepository;
    private final BookingRepository bookingRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final ClientMembershipRepository clientMembershipRepository;
    private final PenaltyService penaltyService;
    private final PromoRedemptionService promoRedemptionService;
    private final LoyaltyPointsService loyaltyPointsService;
    private final com.example.fitlink.payment.service.PaymentService paymentService;
    private final com.example.fitlink.qr.service.QrCredentialService qrCredentialService;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;
    private final com.example.fitlink.common.notification.NotificationService notificationService;
    private final com.example.fitlink.penalty.service.ClientDebtGuard clientDebtGuard;

    @Override
    @Transactional
    public void register(Long classScheduleId, Long clientProfileId, String promoCode,
                         String paymentMethod, Long clientMembershipId) {
        ClassSchedule classSchedule = classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client profile not found: " + clientProfileId));

        // A membership that covers classes is the whole payment, so it wins over
        // whatever method the request also named — there is nothing left to pay.
        ClientMembership membership = clientMembershipId == null
                ? null : requireMembershipCovering(clientMembershipId, client, classSchedule);
        ClassPaymentMethod method = membership != null ? ClassPaymentMethod.MEMBERSHIP
                : "CASH".equalsIgnoreCase(paymentMethod) ? ClassPaymentMethod.CASH
                : ClassPaymentMethod.VISA;

        // US-22b — no new registrations while the client owes money (ClientDebtGuard).
        clientDebtGuard.requireNoDebt(clientProfileId);
        // Nor with a suspended gym (owner rule 2026-09-18).
        SuspensionGate.requireSellable(classSchedule.getGym());
        // Nor while it waits for a new coach after its own was suspended.
        SuspensionGate.requireStaffed(classSchedule);
        // Nor once the gym has called the class off: the waitlist has refused a
        // cancelled class all along, and this path never did.
        if (!Boolean.TRUE.equals(classSchedule.getIsActive())) {
            throw new ConflictException("This class was cancelled.");
        }

        // Only a live row can come back here: a CANCELLED place is history and
        // is left alone (a new place is a new row). A FULL row is just a failed
        // attempt with no money on it, so it is the one row that gets reused.
        Optional<ClassRegistration> existing = classRegistrationRepository
                .findLiveByClassScheduleIdAndClientId(classScheduleId, clientProfileId);

        if (existing.filter(r -> r.getStatus() == RegistrationStatus.REGISTERED).isPresent()) {
            throw new ConflictException("Client is already registered for this class.");
        }
        if (existing.filter(r -> r.getStatus() == RegistrationStatus.ATTENDED).isPresent()) {
            // Used to flip back to REGISTERED on the paid row with no new payment.
            throw new ConflictException("Client has already attended this class.");
        }

        // Can't overlap a 1-on-1 session or another class already registered for.
        java.time.LocalDateTime classStart = classSchedule.getClassDate().atTime(classSchedule.getStartTime());
        java.time.LocalDateTime classEnd = classSchedule.getClassDate().atTime(classSchedule.getEndTime());
        if (bookingRepository.existsOverlappingForClient(clientProfileId, classStart, classEnd)
                || classRegistrationRepository.existsOverlappingForClient(clientProfileId,
                        classSchedule.getClassDate(), classSchedule.getStartTime(), classSchedule.getEndTime())) {
            throw new ConflictException("You already have a session or class at this time.");
        }

        if (classSchedule.getAvailableSlots() <= 0) {
            // Record the failed attempt as FULL instead of just throwing
            // with nothing persisted - reuse an earlier FULL attempt for this
            // client+class pair if there is one, otherwise create it fresh.
            ClassRegistration attempt = existing.orElseGet(() -> ClassRegistration.builder()
                    .classSchedule(classSchedule)
                    .client(client)
                    .build());
            attempt.setStatus(RegistrationStatus.FULL);
            classRegistrationRepository.save(attempt);

            throw new ConflictException("This class is fully booked.");
        }

        // The actual "real-time availability" the client app reads - this
        // number reaching 0 is what makes the class show as full everywhere.
        classSchedule.setAvailableSlots(classSchedule.getAvailableSlots() - 1);
        classScheduleRepository.save(classSchedule);

        ClassRegistration registration = existing.orElseGet(() -> ClassRegistration.builder()
                .classSchedule(classSchedule)
                .client(client)
                .build());
        registration.setStatus(RegistrationStatus.REGISTERED);
        registration.setPaymentMethod(method);
        registration.setClientMembership(membership);
        // Cash is only money once the gym says it arrived; card settles at once,
        // and a membership was settled when it was bought.
        registration.setPaymentConfirmationStatus(method == ClassPaymentMethod.CASH
                ? PaymentConfirmationStatus.PENDING
                : PaymentConfirmationStatus.CONFIRMED);
        // What they owe, before any code is applied. A membership already paid
        // for it; otherwise it starts at the class's list price.
        BigDecimal listPrice = classSchedule.getPriceEgp() != null
                ? classSchedule.getPriceEgp() : BigDecimal.ZERO;
        registration.setPriceEgp(membership != null ? BigDecimal.ZERO : listPrice);
        registration = classRegistrationRepository.save(registration);

        // US-17 — the redemption needs the registration's id, so it runs after
        // the save and the discounted amount is written back. Recording it is
        // what makes the discount real: the gym's cash queue, the unpaid-cash
        // penalty and the revenue reports all read this field, and every one of
        // them used to charge and count the full list price instead.
        // A membership-covered place is skipped: no money changes hands here for a
        // discount to apply to, the same rule prepaid bookings follow.
        if (membership == null
                && promoCode != null && !promoCode.isBlank()
                && listPrice.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal discounted = promoRedemptionService.redeem(promoCode, clientProfileId,
                    PromoContextType.CLASS, registration.getId(), null,
                    classSchedule.getGym().getId(), listPrice);
            registration.setPriceEgp(discounted);
            classRegistrationRepository.save(registration);
        }

        // Booked after the promo has been applied, so the split is taken on
        // what the client actually paid rather than the list price. A cash
        // place is still PENDING here and books when the gym confirms it.
        boolean cashPlace = registration.getPaymentConfirmationStatus()
                == PaymentConfirmationStatus.PENDING;
        if (!cashPlace) {
            // Held, not released: the place is paid for but not yet attended.
            paymentService.recordClassPayment(registration, com.example.fitlink.payment.model.SettlementStatus.HELD);
        }
        qrCredentialService.issueForClass(registration,
                cashPlace ? com.example.fitlink.qr.model.QrSettlementMode.CONFIRM_CASH : com.example.fitlink.qr.model.QrSettlementMode.RELEASE_HELD);

        // The gym runs the class and staffs the room; a place being taken is
        // theirs to know about. Addressed to the manager's user account, since
        // the inbox is keyed by user and a gym has no user id of its own.
        notifyGym(classSchedule, "New class registration",
                client.getUser().getFullName() + " registered for \""
                        + classSchedule.getClassName() + "\" on " + classSchedule.getClassDate() + ".",
                "class.registered",
                Map.of("client", client.getUser().getFullName(),
                       "class", classSchedule.getClassName(),
                       "date", String.valueOf(classSchedule.getClassDate())));
    }

    /** Silently skipped when a gym has no manager attached, which is possible
     *  for seeded rows. */
    private void notifyGym(ClassSchedule schedule, String subject, String message,
                           String messageKey, Map<String, String> params) {
        if (schedule.getGym() != null && schedule.getGym().getManager() != null) {
            notificationService.notify(schedule.getGym().getManager().getId(),
                    subject, message, messageKey, params);
        }
    }

    /** What a place actually costs its holder: the amount recorded when they
     *  registered, or the class's list price for rows taken before that was
     *  kept. The single answer every money question about a place goes through. */
    public static BigDecimal amountDue(ClassRegistration r) {
        if (r.getPriceEgp() != null) return r.getPriceEgp();
        BigDecimal listed = r.getClassSchedule().getPriceEgp();
        return listed != null ? listed : BigDecimal.ZERO;
    }

    /**
     * The membership actually entitles this client to this class, or nothing.
     *
     * Every condition is one a client could plausibly hit — an expired tier, a
     * membership at the wrong gym, one bought as sessions-only, or cash the gym
     * hasn't confirmed yet — so each gets its own message rather than a single
     * "not valid".
     */
    private ClientMembership requireMembershipCovering(Long clientMembershipId,
                                                       ClientProfile client,
                                                       ClassSchedule classSchedule) {
        ClientMembership membership = clientMembershipRepository.findById(clientMembershipId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Membership not found: " + clientMembershipId));

        if (!membership.getClient().getId().equals(client.getId())) {
            throw new ConflictException("This membership doesn't belong to this client.");
        }
        if (membership.getExpiresAt().isBefore(java.time.LocalDateTime.now())) {
            throw new ConflictException("This membership has expired.");
        }
        if (membership.getPaymentConfirmationStatus() != PaymentConfirmationStatus.CONFIRMED) {
            throw new ConflictException(
                    membership.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING
                        ? "This membership isn't active yet — your cash payment still needs to be confirmed."
                        : "This membership was cancelled because the payment wasn't confirmed.");
        }
        if (!membership.getGym().getId().equals(classSchedule.getGym().getId())) {
            throw new ConflictException("This membership is for a different gym.");
        }
        if (!Boolean.TRUE.equals(membership.getMembershipTier().getIncludesClasses())) {
            throw new ConflictException(
                    "\"" + membership.getMembershipTier().getName()
                            + "\" doesn't include class access. Pay for this class separately.");
        }
        return membership;
    }

    @Override
    @Transactional
    public void cancel(Long classScheduleId, Long clientProfileId) {
        ClassRegistration registration = classRegistrationRepository
                .findLiveByClassScheduleIdAndClientId(classScheduleId, clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Registration not found."));

        if (registration.getStatus() != RegistrationStatus.REGISTERED) {
            throw new ConflictException("Registration is not in a cancellable state.");
        }

        // Paid up front: the refund is the payment — all of it, or half inside
        // two hours, with the kept half left held for admin to send to the gym
        // (owner decision 2026-09-18). This used to take the whole payment back
        // off the gym and credit nobody, so the client's money vanished.
        // Nothing paid yet (cash, or a membership place): the late fee rule
        // applies as before.
        BigDecimal refunded = paymentService.refundClientClassCancellation(registration);
        if (refunded.signum() > 0) {
            ClassSchedule cancelled = registration.getClassSchedule();
            notificationService.notify(registration.getClient().getUser().getId(), "Credit added",
                    "EGP " + refunded + " was added to your My Credit balance after you cancelled your class place.",
                    "credit.added", Map.of("amount", String.valueOf(refunded),
                            "reason", "you cancelled your class place"));
            if (CancellationWindow.isWithinPenaltyWindow(
                    java.time.LocalDateTime.of(cancelled.getClassDate(), cancelled.getStartTime()))) {
                notifyGym(cancelled, "Late cancellation",
                        "A client cancelled a class registration within 2 hours of the start time. EGP "
                                + refunded + " of the price was kept as a late-cancellation fee and will be sent "
                                + "to you by FitLink.",
                        "penalty.lateCancellationHeldGym", Map.of("amount", String.valueOf(refunded)));
            }
        } else {
            penaltyService.chargeForLateClassCancellation(registration);
        }

        // Mark cancelled rather than deleting - keeps a record that this
        // client WAS registered and backed out, useful for attendance/
        // no-show tracking later.
        registration.setStatus(RegistrationStatus.CANCELLED);
        classRegistrationRepository.save(registration);
        // Same 2-hour boundary as the refund: an early cancel gives a promo
        // use back, a late one does not (owner decision 2026-09-18).
        promoRedemptionService.clientCancelled(PromoContextType.CLASS, registration.getId(),
                java.time.LocalDateTime.of(registration.getClassSchedule().getClassDate(),
                        registration.getClassSchedule().getStartTime()));

        // Give the slot back so another client can take it.
        ClassSchedule classSchedule = registration.getClassSchedule();
        classSchedule.setAvailableSlots(classSchedule.getAvailableSlots() + 1);
        classScheduleRepository.save(classSchedule);

        // US-43b — let anyone waiting for this class know a spot opened up.
        eventPublisher.publishEvent(new com.example.fitlink.schedule.event.ClassSpotFreedEvent(classSchedule.getId()));

        // The counterpart to the registration notice: a gym told a place was
        // taken has to be told when it comes back, or they staff for a headcount
        // that no longer holds.
        String clientName = registration.getClient().getUser().getFullName();
        notifyGym(classSchedule, "Class registration cancelled",
                clientName + " cancelled their place in \"" + classSchedule.getClassName()
                        + "\" on " + classSchedule.getClassDate() + ".",
                "class.registrationCancelled",
                Map.of("client", clientName,
                       "class", classSchedule.getClassName(),
                       "date", String.valueOf(classSchedule.getClassDate())));
    }

    @Override
    @Transactional
    public void markAttended(Long classScheduleId, Long clientProfileId) {
        ClassRegistration registration = classRegistrationRepository
                .findLiveByClassScheduleIdAndClientId(classScheduleId, clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Registration not found."));

        if (registration.getStatus() != RegistrationStatus.REGISTERED) {
            throw new ConflictException("Only a registered class can be marked attended.");
        }
        registration.setStatus(RegistrationStatus.ATTENDED);
        classRegistrationRepository.save(registration);

        // US-48 — attending a class earns loyalty points, but only when the
        // place was actually paid for. Unpaid cash is penalised, not rewarded.
        if (registration.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED) {
            // Attendance no longer pays out here — the class's QR scan does.
        }
    }

    /**
     * The coach teaching the class, at the door (owner, 2026-09-19). A
     * class-scoped permission: it needs no session or package with the client,
     * and gives no other write on them.
     *
     * <p>From the class's start until {@link
     * ClassAttendanceAutoCompletionScheduler#GRACE_PERIOD_MINUTES} after its end
     * — before, nobody has turned up yet; after, the job has marked whoever is
     * left. The gym's own marking has a window of its own (markAttendedAsGym).
     *
     * <p>Like every other way to ATTENDED, this moves no money and earns no
     * points: the class's QR scan does both, and still can afterwards.
     */
    @Override
    @Transactional
    public void markAttendedAsCoach(Long classScheduleId, Long clientProfileId, Long coachUserId) {
        ClassSchedule classSchedule = classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        if (classSchedule.getCoachProfile() == null
                || !classSchedule.getCoachProfile().getUser().getId().equals(coachUserId)) {
            throw new ResourceNotFoundException("Registration not found.");
        }
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        java.time.LocalDateTime start = classSchedule.getClassDate().atTime(classSchedule.getStartTime());
        java.time.LocalDateTime closes = classSchedule.getClassDate().atTime(classSchedule.getEndTime())
                .plusMinutes(ClassAttendanceAutoCompletionScheduler.GRACE_PERIOD_MINUTES);
        if (now.isBefore(start)) {
            throw new ConflictException("Attendance can be marked once the class has started.");
        }
        if (now.isAfter(closes)) {
            throw new ConflictException("Attendance for this class can no longer be marked.");
        }
        markAttended(classScheduleId, clientProfileId);
    }

    /**
     * The gym running the class marks a place attended only once the class
     * has ended, and then at any time — no cut-off (owner, 2026-09-19). Before
     * the end the room is still the coach's to take (markAttendedAsCoach).
     * The same rule holds for the whole class at once (markAllAttendedForClass).
     */
    @Override
    @Transactional
    public void markAttendedAsGym(Long classScheduleId, Long clientProfileId) {
        ClassSchedule classSchedule = classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        requireEnded(classSchedule);
        markAttended(classScheduleId, clientProfileId);
    }

    private static void requireEnded(ClassSchedule classSchedule) {
        if (java.time.LocalDateTime.now().isBefore(
                classSchedule.getClassDate().atTime(classSchedule.getEndTime()))) {
            throw new ConflictException("Attendance can be marked once the class has ended.");
        }
    }

    @Override
    @Transactional
    public void markAllAttendedForClass(Long classScheduleId, Long gymId) {
        ClassSchedule classSchedule = classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        if (!classSchedule.getGym().getId().equals(gymId)) {
            throw new ConflictException("This class doesn't belong to this gym.");
        }
        requireEnded(classSchedule);
        for (ClassRegistration registration : classRegistrationRepository.findByClassScheduleId(classScheduleId)) {
            if (registration.getStatus() == RegistrationStatus.REGISTERED) {
                markAttended(classScheduleId, registration.getClient().getId());
            }
        }
    }
}
