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

    private final com.example.fitlink.payment.service.CardPaymentGate cardPaymentGate;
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
    private final com.example.fitlink.token.service.TokenCheckout tokenCheckout;

    @Override
    @Transactional
    public void register(Long classScheduleId, Long clientProfileId, String promoCode,
                         String paymentMethod, Long clientMembershipId) {
        // Locked: the free-place check below and the decrement after it must
        // not interleave with another taker's — a FitLink client, an external
        // attendee the gym is adding, or an admin restoring a place. Two
        // unlocked read-then-writes of available_slots each saw the last place.
        ClassSchedule classSchedule = classScheduleRepository.findByIdForUpdate(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client profile not found: " + clientProfileId));

        // A membership that covers classes is the whole payment, so it wins over
        // whatever method the request also named — there is nothing left to pay.
        ClientMembership membership = clientMembershipId == null
                ? null : requireMembershipCovering(clientMembershipId, client, classSchedule);
        // Card or Tokens; cash is refused (PaymentMethod.from).
        ClassPaymentMethod method = membership != null ? ClassPaymentMethod.MEMBERSHIP
                : com.example.fitlink.common.model.PaymentMethod.from(paymentMethod)
                        == com.example.fitlink.common.model.PaymentMethod.TOKENS
                ? ClassPaymentMethod.TOKENS : ClassPaymentMethod.VISA;
        // SA-09: no card sale without a gateway to charge it. A free class
        // charges nothing, so it needs none.
        if (method == ClassPaymentMethod.VISA && classSchedule.getPriceEgp() != null
                && classSchedule.getPriceEgp().signum() > 0) {
            cardPaymentGate.requireAvailable();
        }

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
        if (existing.filter(r -> r.getStatus() == RegistrationStatus.COMPLETED).isPresent()) {
            // Used to flip back to REGISTERED on the paid row with no new payment.
            throw new ConflictException("Client has already attended this class.");
        }
        if (existing.filter(r -> r.getStatus() == RegistrationStatus.NO_SHOW).isPresent()) {
            throw new ConflictException("You were marked as a no-show for this class.");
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
        // Card and Tokens settle at once, and a membership was settled when it
        // was bought.
        registration.setPaymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED);
        // What they owe, before any code is applied. A membership already paid
        // for it; otherwise it starts at the class's list price.
        BigDecimal listPrice = classSchedule.getPriceEgp() != null
                ? classSchedule.getPriceEgp() : BigDecimal.ZERO;
        registration.setPriceEgp(membership != null ? BigDecimal.ZERO : listPrice);
        registration = classRegistrationRepository.save(registration);

        // US-17 — the redemption needs the registration's id, so it runs after
        // the save and the discounted amount is written back. Recording it is
        // what makes the discount real: the payment, the Token cost and the
        // revenue reports all read this field, and they used to charge and
        // count the full list price instead.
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
        // what the client actually paid rather than the list price. Held, not
        // released: the place is paid for but not yet attended.
        paymentService.recordClassPayment(registration, com.example.fitlink.payment.model.SettlementStatus.HELD);
        // Tokens: the same place and held payment, then the Tokens for it —
        // last, so a shortfall rolls the place back too (phase_bu).
        if (method == ClassPaymentMethod.TOKENS) {
            tokenCheckout.classPlace(registration);
        }
        qrCredentialService.issueForClass(registration, com.example.fitlink.qr.model.QrSettlementMode.RELEASE_HELD);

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
     * membership at the wrong gym, one bought as sessions-only, or one whose
     * payment never went through — so each gets its own message rather than a
     * single "not valid".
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
                        ? "This membership isn't active yet."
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
        ClassRegistration live = classRegistrationRepository
                .findLiveByClassScheduleIdAndClientId(classScheduleId, clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Registration not found."));
        // Locked, as every status change is (an admin, a scan, a completion).
        ClassRegistration registration = classRegistrationRepository.findByIdForUpdate(live.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Registration not found."));

        if (registration.getStatus() != RegistrationStatus.REGISTERED) {
            throw new ConflictException("Registration is not in a cancellable state.");
        }

        // Paid up front: the refund is the payment — all of it, or half inside
        // two hours, with the kept half left held for admin to send to the gym
        // (owner decision 2026-09-18). This used to take the whole payment back
        // off the gym and credit nobody, so the client's money vanished.
        // Nothing paid (a membership place, a free class): the late fee rule
        // applies as before.
        BigDecimal refunded = paymentService.refundClientClassCancellation(registration);
        // The client is told by the refund itself (Tokens or My Credit).
        if (refunded.signum() > 0) {
            ClassSchedule cancelled = registration.getClassSchedule();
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
        registration.setCancelledAt(java.time.LocalDateTime.now());
        registration.setCancelledBy("CLIENT");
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

    /**
     * ATTENDED -> COMPLETED, under the place's row lock. Already COMPLETED is a
     * repeat press and changes nothing; anything but ATTENDED is refused with
     * why. Moves no money and earns no points — the QR scan did both.
     */
    private void complete(Long classScheduleId, Long clientProfileId, String by) {
        ClassRegistration found = classRegistrationRepository
                .findLiveByClassScheduleIdAndClientId(classScheduleId, clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Registration not found."));
        ClassRegistration registration = classRegistrationRepository.findByIdForUpdate(found.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Registration not found."));
        com.example.fitlink.booking.model.BookingLifecycleStatus lifecycle =
                com.example.fitlink.booking.model.BookingLifecycleStatus.of(registration);
        if (lifecycle == com.example.fitlink.booking.model.BookingLifecycleStatus.COMPLETED) return;
        if (lifecycle != com.example.fitlink.booking.model.BookingLifecycleStatus.ATTENDED) {
            throw new ConflictException(switch (lifecycle) {
                case UPCOMING, ACTIVE -> "The client's QR code hasn't been scanned yet. Scan it to check them in, "
                        + "then mark their place completed.";
                case NO_SHOW -> "This place was marked as a no-show.";
                default -> "This place can't be marked as completed.";
            });
        }
        registration.setStatus(RegistrationStatus.COMPLETED);
        registration.setCompletedAt(java.time.LocalDateTime.now());
        registration.setCompletedBy(by);
        classRegistrationRepository.save(registration);
    }

    /**
     * The coach teaching the class (owner, 2026-09-19), now on the session
     * rule (2026-09-24): a place is completed after its QR was scanned, at any
     * time — no window, since the end time no longer completes anything.
     */
    @Override
    @Transactional
    public void completeAsCoach(Long classScheduleId, Long clientProfileId, Long coachUserId) {
        ClassSchedule classSchedule = classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        if (classSchedule.getCoachProfile() == null
                || !classSchedule.getCoachProfile().getUser().getId().equals(coachUserId)) {
            throw new ResourceNotFoundException("Registration not found.");
        }
        complete(classScheduleId, clientProfileId, "COACH");
    }

    @Override
    @Transactional
    public void completeAsGym(Long classScheduleId, Long clientProfileId) {
        ClassSchedule classSchedule = classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        requireNoCoach(classSchedule);
        complete(classScheduleId, clientProfileId, "GYM");
    }

    // ── External attendees (phase_bq) ────────────────────────────────────────

    /**
     * A person who booked the class with the gym directly, outside FitLink,
     * given a place by the gym. It is a place and nothing more: no FitLink
     * client, no payment (NOT_APPLICABLE), no QR code, membership, promo or
     * points, and no notification. It comes off {@code available_slots} under
     * the class row's lock — the same count and the same lock a FitLink
     * registration takes — so the two together can never overfill a class.
     */
    @Override
    @Transactional
    public Long addExternalAttendee(Long gymId, Long classScheduleId, String clientName, String clientPhone) {
        ClassSchedule classSchedule = classScheduleRepository.findByIdForUpdate(classScheduleId)
                .filter(s -> s.getGym().getId().equals(gymId))
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        if (!Boolean.TRUE.equals(classSchedule.getIsActive())) {
            throw new ConflictException("This class was cancelled.");
        }
        if (!classSchedule.getClassDate().atTime(classSchedule.getEndTime()).isAfter(java.time.LocalDateTime.now())) {
            throw new ConflictException("This class has already ended.");
        }
        if (classSchedule.getAvailableSlots() <= 0) {
            throw new ConflictException("This class is fully booked.");
        }
        classSchedule.setAvailableSlots(classSchedule.getAvailableSlots() - 1);
        classScheduleRepository.save(classSchedule);

        ClassRegistration place = classRegistrationRepository.save(ClassRegistration.builder()
                .classSchedule(classSchedule)
                .bookingSource(com.example.fitlink.booking.model.BookingSource.EXTERNAL)
                .externalClientName(clientName.strip())
                .externalClientPhone(clientPhone.strip())
                .status(RegistrationStatus.REGISTERED)
                .paymentMethod(null)
                .paymentConfirmationStatus(PaymentConfirmationStatus.NOT_APPLICABLE)
                // Whatever they paid, they paid the gym; FitLink charged nothing.
                .priceEgp(BigDecimal.ZERO)
                .build());
        return place.getId();
    }

    @Override
    @Transactional
    public void updateExternalAttendee(Long gymId, Long classScheduleId, Long registrationId,
                                       String clientName, String clientPhone) {
        ClassRegistration place = requireGymsExternal(gymId, classScheduleId, registrationId);
        if (place.getStatus() == RegistrationStatus.CANCELLED) {
            throw new ConflictException("This place was cancelled.");
        }
        place.setExternalClientName(clientName.strip());
        place.setExternalClientPhone(clientPhone.strip());
        classRegistrationRepository.save(place);
    }

    /**
     * Whenever the gym likes — before the class, inside two hours, after it
     * started — since no FitLink cancellation rule is about this attendee. The
     * place goes back to the class: no refund, fee, promo or message. A second
     * press changes nothing.
     */
    @Override
    @Transactional
    public void cancelExternalAttendee(Long gymId, Long classScheduleId, Long registrationId) {
        ClassRegistration place = requireGymsExternal(gymId, classScheduleId, registrationId);
        if (place.getStatus() == RegistrationStatus.CANCELLED) return;
        if (place.getStatus() != RegistrationStatus.REGISTERED) {
            throw new ConflictException("Only a live place can be cancelled.");
        }
        place.setStatus(RegistrationStatus.CANCELLED);
        place.setCancelledAt(java.time.LocalDateTime.now());
        place.setCancelledBy("GYM");
        classRegistrationRepository.save(place);

        ClassSchedule classSchedule = classScheduleRepository.findByIdForUpdate(classScheduleId).orElseThrow();
        classSchedule.setAvailableSlots(Math.min(classSchedule.getTotalSlots(), classSchedule.getAvailableSlots() + 1));
        classScheduleRepository.save(classSchedule);
        if (classSchedule.getClassDate().atTime(classSchedule.getStartTime()).isAfter(java.time.LocalDateTime.now())) {
            eventPublisher.publishEvent(new com.example.fitlink.schedule.event.ClassSpotFreedEvent(classScheduleId));
        }
    }

    /** Locked, external, in this class, and the class this gym's — 404 otherwise. */
    private ClassRegistration requireGymsExternal(Long gymId, Long classScheduleId, Long registrationId) {
        return classRegistrationRepository.findByIdForUpdate(registrationId)
                .filter(ClassRegistration::isExternal)
                .filter(r -> r.getClassSchedule().getId().equals(classScheduleId))
                .filter(r -> r.getClassSchedule().getGym().getId().equals(gymId))
                .orElseThrow(() -> new ResourceNotFoundException("Registration not found."));
    }

    private static void requireNoCoach(ClassSchedule classSchedule) {
        if (classSchedule.getCoachProfile() != null) {
            throw new ConflictException("This class's coach marks its places completed.");
        }
    }

    @Override
    @Transactional
    public void completeAllAttendedForClass(Long classScheduleId, Long gymId) {
        ClassSchedule classSchedule = classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        if (!classSchedule.getGym().getId().equals(gymId)) {
            throw new ConflictException("This class doesn't belong to this gym.");
        }
        requireNoCoach(classSchedule);
        for (ClassRegistration registration : classRegistrationRepository.findByClassScheduleId(classScheduleId)) {
            if (com.example.fitlink.booking.model.BookingLifecycleStatus.of(registration)
                    == com.example.fitlink.booking.model.BookingLifecycleStatus.ATTENDED) {
                complete(classScheduleId, registration.getClient().getId(), "GYM");
            }
        }
    }
}
