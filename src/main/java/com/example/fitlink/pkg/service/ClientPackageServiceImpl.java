package com.example.fitlink.pkg.service;

import com.example.fitlink.common.util.ApprovalGate;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentMethod;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.loyalty.service.LoyaltyPointsService;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.pkg.dto.PackageDtos.ClientPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.CoachPackageClientResponse;
import com.example.fitlink.pkg.dto.PackageDtos.PurchasePackageRequest;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.payment.model.SettlementStatus;

import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.model.CoachPackage;
import com.example.fitlink.pkg.model.PackageType;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.pkg.repository.CoachPackageRepository;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ClientPackageServiceImpl implements ClientPackageService {

    private final ClientPackageRepository clientPackageRepository;
    private final CoachPackageRepository  coachPackageRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final BookingRepository       bookingRepository;
    private final ClientMembershipRepository clientMembershipRepository;
    private final PromoRedemptionService  promoRedemptionService;
    private final NotificationService     notificationService;
    private final LoyaltyPointsService    loyaltyPointsService;
    private final PaymentService          paymentService;
    private final com.example.fitlink.pkg.repository.PackageVisitRepository packageVisitRepository;
    private final com.example.fitlink.penalty.service.ClientDebtGuard clientDebtGuard;
    private final com.example.fitlink.auth.web.ClientContact clientContact;

    @Override
    @Transactional
    public ClientPackageResponse purchase(PurchasePackageRequest request) {
        // Locked, not merely loaded. Both rules below count what this client
        // already holds and then insert — and nothing in the schema can refuse
        // a duplicate, so two requests arriving together each counted zero and
        // each bought. See ClientProfileRepository.findByIdForUpdate.
        ClientProfile client = clientProfileRepository.findByIdForUpdate(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + request.clientProfileId()));
        CoachPackage coachPackage = coachPackageRepository.findById(request.coachPackageId())
                .orElseThrow(() -> new ResourceNotFoundException("Package not found: " + request.coachPackageId()));

        if (!Boolean.TRUE.equals(coachPackage.getIsActive())) {
            throw new ConflictException("This package is no longer available.");
        }
        ApprovalGate.requireSellable(coachPackage.getCoach());
        // An in-person package is the gym's floor, paused with a suspended gym
        // (owner decision 2026-09-19). An affiliated coach sells no BOTH.
        if (coachPackage.getDeliveryMode() != com.example.fitlink.pkg.model.PackageDelivery.ONLINE) {
            com.example.fitlink.common.util.SuspensionGate.requireInPersonSellable(coachPackage.getCoach());
        }
        // Not while the client owes money (owner rule 2026-09-18).
        clientDebtGuard.requireNoDebt(client.getId());

        // A client can only have one active package per coach at a time —
        // owning ANY active package with this coach blocks buying another.
        if (hasActivePackageWithCoach(client.getId(), coachPackage.getCoach().getId())) {
            throw new ConflictException("You already have an active package with this coach.");
        }

        // One live purchase per gym: an active package with any of that gym's
        // coaches, or an active membership there, blocks buying another. An
        // independent coach has no gym, so only the per-coach rule above applies.
        Gym gym = coachPackage.getCoach().getAffiliatedGym();
        if (gym != null && hasActivePurchaseAtGym(client.getId(), gym.getId())) {
            throw new ConflictException(
                    "You already have an active package or membership with " + gym.getBusinessName()
                    + ". Use it up or let it expire before buying another.");
        }

        PaymentMethod method = PaymentMethod.from(request.paymentMethod());

        ClientPackage saved = clientPackageRepository.save(ClientPackage.builder()
                .client(client)
                .coachPackage(coachPackage)
                .coach(coachPackage.getCoach())
                .sessionsRemaining(coachPackage.getPackageType() == PackageType.SESSION_COUNT
                        ? coachPackage.getSessionCount() : null)
                // Runs out when its last day is over, not partway through the
                // day after: expiry lands at midnight opening the expiry date,
                // so the whole of that date is already outside it. Same rule
                // memberships follow, and it means two clients who bought the
                // same package on the same day lose it together rather than at
                // whatever time each happened to pay.
                // A session-count package has no expiry at all — it lasts until
                // the sessions are used.
                .expiresAt(coachPackage.getPackageType() == PackageType.TIME_BASED
                        ? LocalDateTime.now().plusDays(coachPackage.getDurationDays())
                                .toLocalDate().atStartOfDay()
                        : null)
                .pricePaid(coachPackage.getPrice())
                .coachAssignmentPending(Boolean.TRUE.equals(request.randomCoach()))
                .paymentMethod(method)
                // Cash hasn't actually been handed over yet — the coach/gym has
                // to confirm receipt before this package can be used.
                .paymentConfirmationStatus(method == PaymentMethod.CASH
                        ? PaymentConfirmationStatus.PENDING : PaymentConfirmationStatus.CONFIRMED)
                .build());

        // US-17 — redeemed after the row exists so the redemption's contextId
        // (this package purchase) is stable, then the discounted price overwrites it.
        if (request.promoCode() != null && !request.promoCode().isBlank()) {
            BigDecimal discounted = promoRedemptionService.redeem(request.promoCode(), client.getId(),
                    PromoContextType.PACKAGE, saved.getId(), coachPackage.getCoach().getId(), null,
                    coachPackage.getPrice());
            saved.setPricePaid(discounted);
            saved = clientPackageRepository.save(saved);
        }

        if (saved.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED) {
            // Points ride on the package being usable, not merely paid for — a
            // pending cash purchase earns them when it's confirmed instead. The
            // coach/gym split is booked on exactly the same condition.
            // Points are no longer earned here — they settle on the QR scan,
            // alongside the money. See LoyaltyPointsService. The money is held
            // rather than paid out for the same reason.
            paymentService.recordPackagePayment(saved, SettlementStatus.HELD);
            notificationService.notify(client.getUser().getId(), "Package added",
                    "\"" + coachPackage.getName() + "\" with "
                            + coachPackage.getCoach().getUser().getFullName()
                            + " is now in My Packages and ready to book with.",
                "package.added", java.util.Map.of("package", String.valueOf(coachPackage.getName()), "coach", String.valueOf(coachPackage.getCoach().getUser().getFullName())));
        }

        // No code is minted here. A package pass is drawn on demand in the
        // client's signed-in app, thirty seconds at a time and bound to that
        // device — see QrHolderController.packagePass.

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientPackageResponse> listForClient(Long clientProfileId) {
        return clientPackageRepository.findByClientId(clientProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ClientPackage requireValidCredit(Long clientPackageId, Long clientProfileId,
                                            boolean sessionIsOnline, Long coachProfileId) {
        ClientPackage cp = findClientPackage(clientPackageId);
        // The package id arrives in the booking body, which OwnershipGuard never
        // reads. Without this, any client could book free sessions on somebody
        // else's package and the coach's scan would take the owner's session
        // (re-verification 2026-09-18, RV-02). 404, like every ownership refusal.
        if (!cp.getClient().getId().equals(clientProfileId)) {
            throw new ResourceNotFoundException("Package not found: " + clientPackageId);
        }

        // A package is bought from one specific coach, so it can only pay for
        // that coach's sessions — who trains you is fixed by the purchase. The
        // exception is a "Random" purchase still awaiting the gym's assignment,
        // which has no fixed coach yet.
        if (!Boolean.TRUE.equals(cp.getCoachAssignmentPending())
                && !cp.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This package is only valid for sessions with "
                    + cp.getCoach().getUser().getFullName() + ".");
        }

        if (cp.getPaymentConfirmationStatus() != PaymentConfirmationStatus.CONFIRMED) {
            throw new ConflictException(cp.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING
                    ? "This package isn't active yet — your cash payment still needs to be confirmed."
                    : "This package was cancelled because the payment wasn't confirmed.");
        }

        // A BOTH package covers either, from one pool of credits — the client
        // picks the format per session rather than at purchase.
        if (!cp.getCoachPackage().getDeliveryMode().covers(sessionIsOnline)) {
            throw new ConflictException(sessionIsOnline
                    ? "This package is only valid for in-person sessions."
                    : "This package is only valid for online sessions.");
        }
        if (cp.getExpiresAt() != null && cp.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ConflictException("This package has expired.");
        }
        if (cp.getSessionsRemaining() != null) {
            long reserved = reservedSessions(clientPackageId);
            if (reserved >= cp.getSessionsRemaining()) {
                throw new ConflictException("No sessions remaining on this package.");
            }
        }
        return cp;
    }

    @Override
    @Transactional
    public void consumeSessionIfApplicable(Long clientPackageId) {
        ClientPackage cp = findClientPackage(clientPackageId);
        if (cp.getSessionsRemaining() != null) {
            cp.setSessionsRemaining(Math.max(0, cp.getSessionsRemaining() - 1));
            clientPackageRepository.save(cp);
        }
    }

    @Override
    @Transactional
    public boolean takeSessionForCompletedBooking(Booking booking) {
        ClientPackage cp = booking.getClientPackage();
        if (cp == null || cp.getSessionsRemaining() == null) return false;
        // Scan + completion (owner brief 2026-09-25): a session completed with
        // no scan behind it takes nothing.
        if (booking.getAttendedAt() == null) return false;
        LocalDateTime now = LocalDateTime.now();
        if (bookingRepository.claimPackageSession(booking.getId(), now) == 0) return false;
        booking.setPackageSessionUsedAt(now);
        consumeSessionIfApplicable(cp.getId());
        return true;
    }

    @Override
    @Transactional
    public boolean returnSessionIfTaken(Booking booking) {
        ClientPackage cp = booking.getClientPackage();
        if (cp == null || cp.getSessionsRemaining() == null) return false;
        if (booking.getPackageSessionUsedAt() == null) return false;
        if (bookingRepository.releasePackageSession(booking.getId()) == 0) return false;
        booking.setPackageSessionUsedAt(null);
        cp.returnOneSession();
        clientPackageRepository.save(cp);
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public long reservedSessions(Long clientPackageId) {
        return bookingRepository.countConfirmedByClientPackageId(clientPackageId)
                + packageVisitRepository.countPendingByClientPackageId(clientPackageId);
    }

    @Override
    @Transactional(readOnly = true)
    public ClientPackage requireScannable(Long clientPackageId) {
        ClientPackage cp = findClientPackage(clientPackageId);
        if (cp.getPaymentConfirmationStatus() == PaymentConfirmationStatus.REJECTED) {
            throw new ConflictException("This package was cancelled because the payment wasn't confirmed.");
        }
        if (Boolean.TRUE.equals(cp.getCoachAssignmentPending())) {
            throw new ConflictException("The gym hasn't assigned a coach to this package yet.");
        }
        if (cp.getExpiresAt() != null && cp.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ConflictException("This package has expired.");
        }
        if (cp.getSessionsRemaining() != null) {
            // Live bookings and walk-ins waiting for the coach hold their
            // sessions; a new walk-in may only claim one nobody holds.
            long reserved = reservedSessions(clientPackageId);
            if (cp.getSessionsRemaining() - reserved <= 0) {
                throw new ConflictException(cp.getSessionsRemaining() <= 0
                        ? "No sessions left on this package."
                        : "Every session left on this package is already booked.");
            }
        }
        return cp;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientPackageResponse> listPendingAssignmentsForGym(Long gymId) {
        return clientPackageRepository.findPendingAssignmentByGymId(gymId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public ClientPackageResponse assignCoach(Long clientPackageId, Long newCoachPackageId) {
        ClientPackage cp = findClientPackage(clientPackageId);
        CoachPackage newCoachPackage = coachPackageRepository.findById(newCoachPackageId)
                .orElseThrow(() -> new ResourceNotFoundException("Package not found: " + newCoachPackageId));

        cp.setCoachPackage(newCoachPackage);
        cp.setCoach(newCoachPackage.getCoach());
        cp.setCoachAssignmentPending(false);
        return toResponse(clientPackageRepository.save(cp));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachPackageClientResponse> listForCoach(Long coachProfileId) {
        var sold = clientPackageRepository.findByCoachId(coachProfileId);
        var reachable = clientContact.reachable(sold.stream().map(p -> p.getClient().getId()).toList());
        return sold.stream().map(p -> new CoachPackageClientResponse(
                p.getId(),
                p.getClient().getId(),
                p.getClient().getUser().getFullName(),
                p.getCoachPackage().getId(),
                p.getCoachPackage().getName(),
                p.getCoachPackage().getPackageType().name(),
                p.getCoachPackage().getSessionCount(),
                p.getSessionsRemaining(),
                p.getExpiresAt(),
                p.getPurchasedAt(),
                reachable.contains(p.getClient().getId())
        )).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientPackageResponse> listPendingPaymentsForCoach(Long coachProfileId) {
        return clientPackageRepository.findPendingPaymentByCoachId(coachProfileId)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientPackageResponse> listPendingPaymentsForGym(Long gymId) {
        return clientPackageRepository.findPendingPaymentByGymId(gymId)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public ClientPackageResponse confirmPayment(Long clientPackageId) {
        ClientPackage cp = requirePendingPayment(clientPackageId);
        cp.setPaymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED);
        ClientPackage saved = clientPackageRepository.save(cp);
        // Points are no longer earned here — they settle on the QR scan,
        // alongside the money. See LoyaltyPointsService.
        // The cash has now actually been handed over, so this is the moment the
        // sale becomes revenue and the gym's share of it becomes real.
        paymentService.recordPackagePayment(saved);

        notificationService.notify(saved.getClient().getUser().getId(), "Package activated",
                "Your cash payment for \"" + saved.getCoachPackage().getName()
                        + "\" was confirmed. The package is ready to use.",
                "package.activated", java.util.Map.of("package", String.valueOf(saved.getCoachPackage().getName())));
        return toResponse(saved);
    }

    @Override
    @Transactional
    public ClientPackageResponse rejectPayment(Long clientPackageId) {
        ClientPackage cp = requirePendingPayment(clientPackageId);
        cp.setPaymentConfirmationStatus(PaymentConfirmationStatus.REJECTED);
        ClientPackage saved = clientPackageRepository.save(cp);

        notificationService.notify(saved.getClient().getUser().getId(), "Package not activated",
                "Your cash payment for \"" + saved.getCoachPackage().getName()
                        + "\" wasn't confirmed, so the purchase was cancelled. "
                        + "You can buy it again once the payment is settled.",
                "package.notActivated", java.util.Map.of("package", String.valueOf(saved.getCoachPackage().getName())));
        return toResponse(saved);
    }

    @Override
    @Transactional
    public int sweepStalePendingPayments(int afterDays) {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(afterDays);
        List<ClientPackage> stale = clientPackageRepository.findPendingPaymentBefore(cutoff);
        for (ClientPackage cp : stale) {
            cp.setPaymentConfirmationStatus(PaymentConfirmationStatus.REJECTED);
            notificationService.notify(cp.getClient().getUser().getId(), "Package purchase expired",
                    "Your cash payment for \"" + cp.getCoachPackage().getName() + "\" wasn't confirmed "
                            + "within " + afterDays + " days, so the purchase was cancelled. "
                            + "You can buy it again whenever you're ready.",
                "package.purchaseExpired", java.util.Map.of("package", String.valueOf(cp.getCoachPackage().getName())));
        }
        clientPackageRepository.saveAll(stale);
        return stale.size();
    }

    /** Both decisions are one-shot — a settled purchase can't be flipped later. */
    private ClientPackage requirePendingPayment(Long clientPackageId) {
        ClientPackage cp = findClientPackage(clientPackageId);
        if (cp.getPaymentConfirmationStatus() != PaymentConfirmationStatus.PENDING) {
            throw new ConflictException("This purchase has already been settled.");
        }
        return cp;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasAnyActivePackage(Long clientId) {
        return clientPackageRepository.findByClientId(clientId).stream().anyMatch(this::isStillUsable);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasActivePackageWithCoach(Long clientId, Long coachId) {
        return clientPackageRepository.findByClientIdAndCoachId(clientId, coachId).stream()
                .anyMatch(this::isStillUsable);
    }

    /** True when the client holds an unexhausted package with any coach at this
     *  gym, or an unexpired membership there. Shared with the membership side so
     *  both purchase paths enforce the same one-per-gym rule. */
    @Override
    @Transactional(readOnly = true)
    public boolean hasActivePurchaseAtGym(Long clientId, Long gymId) {
        LocalDateTime now = LocalDateTime.now();
        boolean activePackage = clientPackageRepository.findByClientIdAndGymId(clientId, gymId).stream()
                .anyMatch(this::isStillUsable);
        if (activePackage) return true;
        return clientMembershipRepository.findByClientIdAndGymId(clientId, gymId).stream()
                .anyMatch(m -> m.getPaymentConfirmationStatus() != PaymentConfirmationStatus.REJECTED
                        && m.getExpiresAt().isAfter(now));
    }

    private boolean isStillUsable(ClientPackage p) {
        // PENDING still blocks — an unconfirmed claim on the gym is live until
        // it's accepted or rejected. Only REJECTED frees the client to re-buy.
        if (p.getPaymentConfirmationStatus() == PaymentConfirmationStatus.REJECTED) return false;
        boolean notExpired = p.getExpiresAt() == null || p.getExpiresAt().isAfter(LocalDateTime.now());
        boolean hasSessionsLeft = p.getSessionsRemaining() == null
                || p.getSessionsRemaining() - reservedSessions(p.getId()) > 0;
        return notExpired && hasSessionsLeft;
    }

    private ClientPackage findClientPackage(Long clientPackageId) {
        return clientPackageRepository.findById(clientPackageId)
                .orElseThrow(() -> new ResourceNotFoundException("Client package not found: " + clientPackageId));
    }

    private ClientPackageResponse toResponse(ClientPackage p) {
        // Shows the client what's actually still available, not just the raw
        // stored count — a CONFIRMED (not yet COMPLETED) booking already
        // reserves a credit, so it should read as "used" immediately rather
        // than waiting for completion to decrement the persisted value.
        Integer sessionsRemaining = p.getSessionsRemaining();
        long reserved = sessionsRemaining != null ? reservedSessions(p.getId()) : 0;
        Integer effectiveRemaining = sessionsRemaining != null
                ? (int) Math.max(0, sessionsRemaining - reserved)
                : null;
        Integer purchased = p.getCoachPackage().getSessionCount();
        return new ClientPackageResponse(
                p.getId(),
                p.getCoachPackage().getId(),
                p.getCoachPackage().getName(),
                p.getCoachPackage().getPackageType().name(),
                p.getCoach().getId(),
                p.getCoach().getUser().getFullName(),
                effectiveRemaining,
                p.getExpiresAt(),
                p.getPurchasedAt(),
                p.getPricePaid(),
                p.getCoachPackage().getDeliveryMode().name(),
                p.getCoachPackage().getDeliveryMode().isOnlineOnly(),
                p.getCoachAssignmentPending(),
                p.getPaymentMethod() != null ? p.getPaymentMethod().name() : null,
                p.getPaymentConfirmationStatus().name(),
                p.getClient().getId(),
                p.getClient().getUser().getFullName(),
                p.getCoachPackage().getIncludesDietPlan(),
                sessionsRemaining == null ? null : purchased,
                sessionsRemaining == null || purchased == null ? null : Math.max(0, purchased - sessionsRemaining),
                sessionsRemaining == null ? null : (int) reserved,
                sessionsRemaining
        );
    }
}
