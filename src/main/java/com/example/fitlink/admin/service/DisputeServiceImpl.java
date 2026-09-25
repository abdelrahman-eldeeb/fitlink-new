package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.*;
import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.model.DisputeStatus;
import com.example.fitlink.admin.repository.DisputeRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.CreditNotifier;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.rating.model.RatingRules;
import com.example.fitlink.rating.repository.CoachRatingRepository;
import com.example.fitlink.rating.repository.GymRatingRepository;
import com.example.fitlink.rating.repository.PackageRatingRepository;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.user.service.SuspensionCascadeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DisputeServiceImpl implements DisputeService {

    /** US-33b — accumulating this many reports auto-suspends the account pending admin review. */
    private static final int AUTO_SUSPEND_THRESHOLD = 5;

    private final DisputeRepository           disputeRepository;
    private final BookingRepository           bookingRepository;
    private final UserRepository              userRepository;
    private final ClientProfileRepository     clientProfileRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClientPackageRepository     clientPackageRepository;
    private final ClientMembershipRepository  clientMembershipRepository;
    private final CoachRatingRepository       coachRatingRepository;
    private final GymRatingRepository         gymRatingRepository;
    private final PackageRatingRepository     packageRatingRepository;
    private final SuspensionCascadeService     suspensionCascadeService;
    private final CreditNotifier              creditNotifier;
    private final NotificationService         notificationService;
    private final PaymentService              paymentService;
    private final EarningsCreditService       earningsCreditService;
    private final com.example.fitlink.token.service.ClientRefunds clientRefunds;
    private final com.example.fitlink.payment.service.FinancialLedgerService ledger;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;
    private final com.example.fitlink.payment.service.RefundClosureService refundClosure;

    /** Completes CreditNotifier's "... was taken from your My Credit balance
     *  for <reason>" on the provider's side of a granted refund. */
    private static final String REASON_DISPUTE_REFUND = "a dispute resolved in the client's favour";

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    @Override
    @Transactional
    public DisputeResponse raise(RaiseDisputeRequest request) {
        var booking = bookingRepository.findById(request.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Booking not found: " + request.bookingId()));
        var user = requireBuyer(booking.getClient());
        boolean happened = booking.getStatus() == com.example.fitlink.booking.model.BookingStatus.COMPLETED
                || (booking.getStatus() == com.example.fitlink.booking.model.BookingStatus.CONFIRMED
                    && booking.getScheduledEnd().isBefore(LocalDateTime.now()));
        if (!happened) {
            throw new ConflictException("A problem can be reported once the session has taken place.");
        }
        requireNoExistingDispute(
                disputeRepository.findByBookingId(booking.getId()), "session");
        requireNotWellRated(coachRatingRepository.findByBookingId(booking.getId())
                .map(r -> r.getStars().intValue()).orElse(null), "session");

        Dispute d = disputeRepository.save(Dispute.builder()
                .booking(booking)
                .classRegistration(null)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());

        // Built before the report is counted: the fifth report runs the
        // suspension cascade, which detaches entities this response reads, and
        // building it afterwards failed every fifth report with a 500.
        DisputeResponse response = toResponse(d);
        incrementReportsAndMaybeAutoSuspend(booking.getCoach().getUser());

        return response;
    }

    @Override
    @Transactional
    public DisputeResponse raiseForClass(Long classRegistrationId, RaiseDisputeRequest request) {
        ClassRegistration reg = classRegistrationRepository.findById(classRegistrationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Class registration not found: " + classRegistrationId));
        var user = requireBuyer(reg.getClient());
        var schedule = reg.getClassSchedule();
        boolean happened = reg.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED
                || (reg.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.REGISTERED
                    && LocalDateTime.of(schedule.getClassDate(), schedule.getEndTime()).isBefore(LocalDateTime.now()));
        if (!happened) {
            throw new ConflictException("A problem can be reported once the class has taken place.");
        }
        requireNoExistingDispute(
                disputeRepository.findByClassRegistrationId(classRegistrationId), "class");
        requireNotWellRated(gymRatingRepository.findByClassRegistrationId(classRegistrationId)
                .map(r -> r.getStars().intValue()).orElse(null), "class");

        Dispute d = disputeRepository.save(Dispute.builder()
                .booking(null)
                .classRegistration(reg)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());

        // Built before the report is counted: the fifth report runs the
        // suspension cascade, which detaches entities this response reads, and
        // building it afterwards failed every fifth report with a 500.
        DisputeResponse response = toResponse(d);
        incrementReportsAndMaybeAutoSuspend(reg.getClassSchedule().getGym().getManager());

        return response;
    }

    /**
     * A package dispute is a session dispute in every respect that matters.
     *
     * The package was sold by a coach, so the report counts against that
     * coach's account on the same threshold, and the refund — if the admin
     * grants one — is the price the client actually paid for it.
     */
    @Override
    @Transactional
    public DisputeResponse raiseForPackage(Long clientPackageId, RaiseDisputeRequest request) {
        ClientPackage cp = clientPackageRepository.findById(clientPackageId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client package not found: " + clientPackageId));
        var user = requireBuyer(cp.getClient());

        requireNoExistingDispute(
                disputeRepository.findByClientPackageId(clientPackageId), "package");
        requireNotWellRated(packageRatingRepository.findByClientPackageId(clientPackageId)
                .map(r -> r.getStars().intValue()).orElse(null), "package");

        Dispute d = disputeRepository.save(Dispute.builder()
                .clientPackage(cp)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());

        // Built before the report is counted: the fifth report runs the
        // suspension cascade, which detaches entities this response reads, and
        // building it afterwards failed every fifth report with a 500.
        DisputeResponse response = toResponse(d);
        incrementReportsAndMaybeAutoSuspend(cp.getCoach().getUser());

        return response;
    }

    /** The membership counterpart — a gym product, so it counts against the
     *  gym's manager exactly as a class dispute does. */
    @Override
    @Transactional
    public DisputeResponse raiseForMembership(Long clientMembershipId, RaiseDisputeRequest request) {
        ClientMembership cm = clientMembershipRepository.findById(clientMembershipId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Membership not found: " + clientMembershipId));
        var user = requireBuyer(cm.getClient());

        requireNoExistingDispute(
                disputeRepository.findByClientMembershipId(clientMembershipId), "membership");
        requireNotWellRated(gymRatingRepository.findByClientMembershipId(clientMembershipId)
                .map(r -> r.getStars().intValue()).orElse(null), "membership");

        Dispute d = disputeRepository.save(Dispute.builder()
                .clientMembership(cm)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());

        // Built before the report is counted: the fifth report runs the
        // suspension cascade, which detaches entities this response reads, and
        // building it afterwards failed every fifth report with a 500.
        DisputeResponse response = toResponse(d);
        incrementReportsAndMaybeAutoSuspend(cm.getGym().getManager());

        return response;
    }

    /**
     * The person reporting a problem is whoever is signed in, and it has to be
     * the client who bought the thing. It used to be a user id taken from the
     * request body, next to a booking id nobody checked, so any client could
     * file reports against any coach's bookings — five of them suspend the
     * coach (audit 2026-09-18, FL-05). A different client is refused as 404,
     * like every other ownership refusal.
     */
    private User requireBuyer(ClientProfile buyer) {
        // An external booking or place (phase_bq) was bought by nobody on FitLink.
        if (buyer == null) throw new ResourceNotFoundException("Not found.");
        sessionOwnership.requireOwnClientProfile(buyer.getId());
        return buyer.getUser();
    }

    /**
     * One report per thing — checked before every raise.
     *
     * This was always the rule, it just wasn't stated anywhere: each
     * findBy*Id returns an Optional, so a second dispute on the same booking
     * would make that lookup throw for good and take the client's card with
     * it. The package and membership columns are uniquely indexed, which
     * turned the same mistake into a 500 from the driver. Both now surface as
     * an ordinary conflict instead.
     */
    private void requireNoExistingDispute(java.util.Optional<Dispute> existing, String noun) {
        if (existing.isPresent()) {
            throw new ConflictException("A problem has already been reported for this " + noun + ".");
        }
    }

    /**
     * A problem report only makes sense on something that went badly.
     *
     * The client may report before rating at all, or alongside a low rating —
     * but not on something they rated well, which is a contradiction the data
     * should never hold. This lived only in the frontend, where it decided
     * whether to show the button; nothing stopped a direct call from filing a
     * report against a five-star package, so the rule is enforced here now.
     *
     * `stars` is the client's own rating for this thing, or null if unrated.
     */
    private void requireNotWellRated(Integer stars, String noun) {
        if (stars != null && !RatingRules.isLow(stars)) {
            throw new ConflictException(
                    "You rated this " + noun + " " + stars + " stars, so it can't also be reported"
                    + " as a problem. Reports are for ratings of "
                    + RatingRules.LOW_RATING_THRESHOLD + " stars or fewer.");
        }
    }

    /** US-33b — every dispute raised against a coach's booking or a gym's
     *  class counts as one report against that provider's account. Once
     *  already suspended, further reports don't re-trigger anything. */
    private void incrementReportsAndMaybeAutoSuspend(User target) {
        if (target.getStatus() == UserStatus.SUSPENDED) return;
        target.setReportCount(target.getReportCount() + 1);
        if (target.getReportCount() >= AUTO_SUSPEND_THRESHOLD) {
            target.setStatus(UserStatus.SUSPENDED);
            target.setAutoSuspended(true);
            // What the account reads on its appeal screen, so it says who and how many.
            target.setSuspensionReason("Automatically suspended pending admin review: reported by clients "
                    + AUTO_SUSPEND_THRESHOLD + " times.");
            target.setSuspendedUntil(null);
            target.setSuspendedAt(java.time.LocalDateTime.now());
        }
        User saved = userRepository.save(target);
        if (saved.getStatus() == UserStatus.SUSPENDED && Boolean.TRUE.equals(saved.getAutoSuspended())) {
            suspensionCascadeService.cascadeForUser(saved);
        }
    }

    @Override
    @Transactional
    public DisputeResponse resolve(Long disputeId, ResolveDisputeRequest request) {
        // Locked, so the one-shot check below holds against a double submit
        // arriving at the same moment, as redeem's does.
        Dispute d = disputeRepository.findByIdForUpdate(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found: " + disputeId));
        // One-shot, because resolving moves money. Without this an admin who
        // double-submitted would claw the provider back twice for one ruling —
        // and a resolved dispute has already left the queue this is called from.
        if (d.getStatus() == DisputeStatus.RESOLVED) {
            throw new ConflictException("This dispute has already been resolved.");
        }
        d.setResolutionNotes(request.resolutionNotes());
        d.setRefundIssued(Boolean.TRUE.equals(request.refundIssued()));
        d.setStatus(DisputeStatus.RESOLVED);
        d.setResolvedAt(LocalDateTime.now());
        // Read before anything is reversed: a fully refunded payment stops
        // being countable, so this is the last moment the figure is legible.
        d.setPaidAmount(amountClientPaid(d));

        // The admin granting the refund is the moment the money stops being the
        // provider's — not when the dispute was raised (nothing is decided yet)
        // and not when the client gets round to claiming it (they might never,
        // and the provider would keep earnings an admin already ruled against).
        if (Boolean.TRUE.equals(d.getRefundIssued())) {
            BigDecimal percentage = requireValidPercentage(request.refundPercentage());
            d.setRefundPercentage(percentage);
            // Whatever came back off the coach and gym is, to the piastre, what
            // the client is owed — the reversal is what decides the figure, not
            // a second sum computed alongside it.
            d.setRefundAmount(reverseProviderEarning(d, percentage));
            // A refunded thing does not stay usable (owner, 2026-09-25): a
            // whole refund ends whatever is still live of it.
            if (percentage.compareTo(ONE_HUNDRED) >= 0) closeRefunded(d);
        }

        notificationService.notify(disputeClientUserId(d), "Dispute resolved",
                "An admin reviewed your report and resolved it."
                        + (Boolean.TRUE.equals(request.refundIssued())
                                ? " A refund was approved — claim it from My Credit." : "")
                        + (request.resolutionNotes() != null && !request.resolutionNotes().isBlank()
                                ? " Notes: " + request.resolutionNotes() : ""),
                Boolean.TRUE.equals(request.refundIssued()) ? "dispute.resolvedRefund" : "dispute.resolved", java.util.Map.of("notes", String.valueOf(request.resolutionNotes())));

        return toResponse(disputeRepository.save(d));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DisputeResponse> listOpen() {
        return disputeRepository.findByStatus(DisputeStatus.OPEN)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DisputeResponse getByBookingId(Long bookingId) {
        return disputeRepository.findByBookingId(bookingId)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No dispute found for booking: " + bookingId));
    }

    @Override
    @Transactional
    public DisputeResponse redeem(Long disputeId) {
        // Locked: the redeemed check below and the refund after it must not
        // interleave with a second tap's — each would see redeemed = false and
        // pay (security review 2026-09-25).
        Dispute d = disputeRepository.findByIdForUpdate(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found: " + disputeId));

        if (!Boolean.TRUE.equals(d.getRefundIssued())) {
            throw new ConflictException("This dispute has no refund to redeem.");
        }
        if (Boolean.TRUE.equals(d.getRedeemed())) {
            throw new ConflictException("This refund has already been redeemed.");
        }

        // The figure was settled when the admin granted the refund: it is the
        // exact sum that came back off the coach and gym, so paying it out here
        // closes the loop rather than opening a second one. Older disputes,
        // resolved before refunds carried an amount, fall back to what the
        // client paid — the whole of it, which is what those rulings meant.
        ClientProfile client = disputeClient(d);
        BigDecimal amount = d.getRefundAmount() != null
                ? d.getRefundAmount()
                : amountClientPaid(d);

        // Back the way the disputed thing was paid for: Tokens or My Credit.
        String why = "your dispute was resolved in your favour";
        if (d.getBooking() != null) clientRefunds.booking(d.getBooking(), amount, why);
        else if (d.getClassRegistration() != null) clientRefunds.classPlace(d.getClassRegistration(), amount, why);
        else if (d.getClientPackage() != null) clientRefunds.clientPackage(d.getClientPackage(), amount, why);
        else if (d.getClientMembership() != null) clientRefunds.membership(d.getClientMembership(), amount, why);
        else {
            // §0.2a 2 — moved in the database, not read-modify-write.
            earningsCreditService.moveClient(client, amount);
            creditNotifier.credited(client.getUser().getId(), amount, why);
        }

        d.setRedeemed(true);
        return toResponse(disputeRepository.save(d));
    }

    private void closeRefunded(Dispute d) {
        if (d.getBooking() != null) refundClosure.closeBooking(d.getBooking());
        else if (d.getClassRegistration() != null) refundClosure.closeClassPlace(d.getClassRegistration());
        else if (d.getClientPackage() != null) refundClosure.closePackage(d.getClientPackage());
        else if (d.getClientMembership() != null) refundClosure.closeMembership(d.getClientMembership());
    }

    /**
     * Claws the granted refund back out of whoever was paid for the thing being
     * disputed, mirroring exactly how the money went in.
     *
     * Bookings, classes and packages each have a {@code payments} row carrying
     * their coach/gym split, so the payment service reverses that row and the
     * two balances together and stays idempotent on the row's COMPLETED status.
     * A membership never writes a payment row — the gym was credited the whole
     * fee directly — so it is reversed directly too, and only if that fee was
     * ever confirmed in the first place.
     */
    private BigDecimal reverseProviderEarning(Dispute d, BigDecimal percentage) {
        if (d.getBooking() != null) {
            return paymentService.refundPortionOfSessionPayment(d.getBooking(), percentage);
        }
        if (d.getClassRegistration() != null) {
            return paymentService.refundPortionOfClassPayment(
                    d.getClassRegistration().getId(), percentage);
        }
        if (d.getClientPackage() != null) {
            return paymentService.refundPortionOfPackagePayment(d.getClientPackage(), percentage);
        }
        // A membership has no payment row to reverse — the gym was credited the
        // whole fee directly, so it is debited directly too, and only if that
        // fee was ever confirmed.
        //
        // Locked, like admin's Send and Send to client (phase_bt), so a Send
        // that commits meanwhile is seen here and not debited from the wrong
        // side. And the percentage is of what the client still has in: money
        // admin already sent back ("Send to client") is not refunded twice, nor
        // taken off a gym that was only ever sent the rest.
        ClientMembership m = clientMembershipRepository.findByIdForUpdate(d.getClientMembership().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found"));
        BigDecimal adminRefunded = m.getAdminRefundedAmount() == null ? BigDecimal.ZERO : m.getAdminRefundedAmount();
        BigDecimal paid = amountPaidForMembership(m).subtract(adminRefunded).max(BigDecimal.ZERO);
        BigDecimal refund = paid.multiply(percentage).divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
        if (m.getSettlementStatus() == com.example.fitlink.payment.model.SettlementStatus.HELD) {
            // Still in admin credit — admin has not sent it to the gym — so it
            // comes back out of admin credit, not off a gym that never had it.
            // QrPayoutService sends only what is left.
            earningsCreditService.debitPlatform(refund, REASON_DISPUTE_REFUND);
        } else {
            earningsCreditService.debitGym(m.getGym(), refund, REASON_DISPUTE_REFUND);
        }
        ledger.membershipRefund(m, refund);
        return refund;
    }

    /**
     * What the client actually handed over for the disputed thing — the figure
     * every refund is a percentage of.
     *
     * Deliberately not the booking's price, the class's list price or the
     * package's sticker price. Those diverge from reality the moment a promo
     * code, a covering membership or unconfirmed cash is involved, and refunding
     * against them hands back money that was never taken.
     */
    private BigDecimal amountClientPaid(Dispute d) {
        if (d.getBooking() != null) {
            return paymentService.amountPaidForBooking(d.getBooking().getId());
        }
        if (d.getClassRegistration() != null) {
            return paymentService.amountPaidForClassRegistration(d.getClassRegistration().getId());
        }
        if (d.getClientPackage() != null) {
            return paymentService.amountPaidForPackage(d.getClientPackage().getId());
        }
        return amountPaidForMembership(d.getClientMembership());
    }

    private BigDecimal amountPaidForMembership(ClientMembership m) {
        return m.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED
                && m.getPricePaid() != null
                ? m.getPricePaid() : BigDecimal.ZERO;
    }

    /** Defaults to the whole thing, so an admin who just ticks "refund" still
     *  gets the all-or-nothing behaviour they had before. */
    private BigDecimal requireValidPercentage(BigDecimal percentage) {
        if (percentage == null) return ONE_HUNDRED;
        if (percentage.compareTo(BigDecimal.ZERO) <= 0
                || percentage.compareTo(ONE_HUNDRED) > 0) {
            throw new ConflictException(
                    "A refund percentage must be greater than 0 and at most 100.");
        }
        return percentage;
    }

    /** A dispute hangs off exactly one of the four sources. */
    private ClientProfile disputeClient(Dispute d) {
        return d.getBooking() != null           ? d.getBooking().getClient()
             : d.getClassRegistration() != null ? d.getClassRegistration().getClient()
             : d.getClientPackage() != null     ? d.getClientPackage().getClient()
             :                                    d.getClientMembership().getClient();
    }

    private Long disputeClientUserId(Dispute d) {
        return disputeClient(d).getUser().getId();
    }

    // ── helper ────────────────────────────────────────────────────────────────

    public DisputeResponse toResponse(Dispute d) {
        // The snapshot once a ruling exists, the live figure while the dispute
        // is still open — which is exactly when the admin needs it, to pick a
        // percentage of something rather than of a number they have to guess.
        return DisputeMapper.toResponse(d,
                d.getPaidAmount() != null ? d.getPaidAmount() : amountClientPaid(d));
    }
}
