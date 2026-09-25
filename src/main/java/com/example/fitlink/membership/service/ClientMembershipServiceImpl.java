package com.example.fitlink.membership.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.model.PaymentMethod;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.loyalty.service.LoyaltyPointsService;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.membership.dto.MembershipDtos.ClientMembershipResponse;
import com.example.fitlink.membership.dto.MembershipDtos.GymMembershipPurchaseResponse;
import com.example.fitlink.membership.dto.MembershipDtos.PurchaseMembershipRequest;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.model.MembershipTier;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.membership.repository.MembershipTierRepository;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.pkg.service.ClientPackageService;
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
public class ClientMembershipServiceImpl implements ClientMembershipService {

    private final ClientMembershipRepository clientMembershipRepository;
    private final MembershipTierRepository   membershipTierRepository;
    private final ClientProfileRepository    clientProfileRepository;
    private final ClientPackageService       clientPackageService;
    private final PromoRedemptionService     promoRedemptionService;
    private final NotificationService        notificationService;
    private final LoyaltyPointsService       loyaltyPointsService;
    private final EarningsCreditService      earningsCreditService;
    private final com.example.fitlink.payment.service.FinancialLedgerService ledger;
    private final com.example.fitlink.penalty.service.ClientDebtGuard clientDebtGuard;
    private final com.example.fitlink.auth.web.ClientContact clientContact;

    /** Completes CreditNotifier's "... was added to your My Credit balance
     *  after <reason>". */
    private static final String REASON_MEMBERSHIP = "a membership was bought";

    @Override
    @Transactional
    public ClientMembershipResponse purchase(PurchaseMembershipRequest request) {
        // The same lock the package side takes, and it has to be the same one:
        // the one-per-gym rule spans both tables, so a package and a membership
        // bought at the same instant have to queue behind each other or they
        // both slip through. See ClientProfileRepository.findByIdForUpdate.
        ClientProfile client = clientProfileRepository.findByIdForUpdate(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + request.clientProfileId()));
        MembershipTier tier = membershipTierRepository.findById(request.membershipTierId())
                .orElseThrow(() -> new ResourceNotFoundException("Membership tier not found: " + request.membershipTierId()));

        if (!Boolean.TRUE.equals(tier.getIsActive())) {
            throw new ConflictException("This membership tier is no longer available.");
        }
        // Owner rules 2026-09-18: not while the client owes money, and never
        // from a suspended gym.
        clientDebtGuard.requireNoDebt(client.getId());
        com.example.fitlink.common.util.SuspensionGate.requireSellable(tier.getGym());

        LocalDateTime now = LocalDateTime.now();

        // One live purchase per gym — an active membership OR an active package
        // with any of that gym's coaches blocks buying another. Same rule the
        // package side enforces, so the two can't be stacked in either order.
        if (clientPackageService.hasActivePurchaseAtGym(client.getId(), tier.getGym().getId())) {
            throw new ConflictException(
                    "You already have an active package or membership with " + tier.getGym().getBusinessName()
                    + ". Use it up or let it expire before buying another.");
        }

        PaymentMethod method = PaymentMethod.from(request.paymentMethod());

        ClientMembership saved = clientMembershipRepository.save(ClientMembership.builder()
                .client(client)
                .membershipTier(tier)
                .gym(tier.getGym())
                .startsAt(now)
                // A membership runs out when its last day is over, not partway
                // through the day after: expiry lands at midnight opening the
                // expiry date, so the whole of that date is already outside it.
                // Truncating also means two people who bought the same tier on
                // the same day lose it together, rather than at whatever time
                // each happened to pay.
                .expiresAt(now.plusDays(tier.getDurationDays()).toLocalDate().atStartOfDay())
                .pricePaid(tier.getPrice())
                .paymentMethod(method)
                // Cash hasn't changed hands yet — the gym confirms receipt
                // before the membership can cover any session.
                .paymentConfirmationStatus(method == PaymentMethod.CASH
                        ? PaymentConfirmationStatus.PENDING : PaymentConfirmationStatus.CONFIRMED)
                .build());

        if (request.promoCode() != null && !request.promoCode().isBlank()) {
            BigDecimal discounted = promoRedemptionService.redeem(request.promoCode(), client.getId(),
                    PromoContextType.MEMBERSHIP, saved.getId(), null, tier.getGym().getId(), tier.getPrice());
            saved.setPricePaid(discounted);
            saved = clientMembershipRepository.save(saved);
        }

        if (saved.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED) {
            // Points are no longer earned here — they settle on the first entry
            // scan, alongside the money. See LoyaltyPointsService.
            //
            // A membership is sold by the gym alone — no coach takes a share —
            // so the whole fee is the gym's. But it is not the gym's YET: a
            // membership nobody has walked in on is a promise, so the fee waits
            // in the platform's holding account until the first entry scan
            // turns it into a thing that happened.
            saved.setSettlementStatus(com.example.fitlink.payment.model.SettlementStatus.HELD);
            saved = clientMembershipRepository.save(saved);
            earningsCreditService.creditPlatform(saved.getPricePaid(), REASON_MEMBERSHIP);
            ledger.membershipPayment(saved);
            notificationService.notify(client.getUser().getId(), "Membership added",
                    "\"" + tier.getName() + "\" at " + tier.getGym().getBusinessName()
                            + " is now in My Memberships, valid until "
                            + saved.getExpiresAt().toLocalDate() + ".",
                "membership.added", java.util.Map.of("tier", String.valueOf(tier.getName()), "gym", String.valueOf(tier.getGym().getBusinessName())));
        }

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GymMembershipPurchaseResponse> listPendingPaymentsForGym(Long gymId) {
        return toGymResponses(clientMembershipRepository.findPendingPaymentByGymId(gymId));
    }

    @Override
    @Transactional
    public ClientMembershipResponse confirmPayment(Long clientMembershipId) {
        ClientMembership m = requirePendingPayment(clientMembershipId);
        m.setPaymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED);
        ClientMembership saved = clientMembershipRepository.save(m);
        // Points are no longer earned here — they settle on the QR scan,
        // alongside the money. See LoyaltyPointsService.
        // The notes are in hand, so the fee becomes the gym's now — the same
        // full amount a card purchase credits at the point of sale.
        earningsCreditService.creditGym(saved.getGym(), saved.getPricePaid(), REASON_MEMBERSHIP);
        ledger.membershipPayment(saved);

        notificationService.notify(saved.getClient().getUser().getId(), "Membership activated",
                "Your cash payment for \"" + saved.getMembershipTier().getName()
                        + "\" was confirmed. Your membership is now active.",
                "membership.activated", java.util.Map.of("tier", String.valueOf(saved.getMembershipTier().getName())));
        return toResponse(saved);
    }

    @Override
    @Transactional
    public ClientMembershipResponse rejectPayment(Long clientMembershipId) {
        ClientMembership m = requirePendingPayment(clientMembershipId);
        m.setPaymentConfirmationStatus(PaymentConfirmationStatus.REJECTED);
        ClientMembership saved = clientMembershipRepository.save(m);

        notificationService.notify(saved.getClient().getUser().getId(), "Membership not activated",
                "Your cash payment for \"" + saved.getMembershipTier().getName()
                        + "\" wasn't confirmed, so the purchase was cancelled. "
                        + "You can buy it again once the payment is settled.",
                "membership.notActivated", java.util.Map.of("tier", String.valueOf(saved.getMembershipTier().getName())));
        return toResponse(saved);
    }

    @Override
    @Transactional
    public int sweepStalePendingPayments(int afterDays) {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(afterDays);
        List<ClientMembership> stale = clientMembershipRepository.findPendingPaymentBefore(cutoff);
        for (ClientMembership m : stale) {
            m.setPaymentConfirmationStatus(PaymentConfirmationStatus.REJECTED);
            notificationService.notify(m.getClient().getUser().getId(), "Membership purchase expired",
                    "Your cash payment for \"" + m.getMembershipTier().getName() + "\" wasn't confirmed "
                            + "within " + afterDays + " days, so the purchase was cancelled. "
                            + "You can buy it again whenever you're ready.",
                "membership.purchaseExpired", java.util.Map.of("tier", String.valueOf(m.getMembershipTier().getName())));
        }
        clientMembershipRepository.saveAll(stale);
        return stale.size();
    }

    /** One-shot: a settled purchase can't be flipped later. */
    private ClientMembership requirePendingPayment(Long clientMembershipId) {
        ClientMembership m = clientMembershipRepository.findById(clientMembershipId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Membership not found: " + clientMembershipId));
        if (m.getPaymentConfirmationStatus() != PaymentConfirmationStatus.PENDING) {
            throw new ConflictException("This purchase has already been settled.");
        }
        return m;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientMembershipResponse> listForClient(Long clientProfileId) {
        return clientMembershipRepository.findByClientId(clientProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<GymMembershipPurchaseResponse> listForGym(Long gymId) {
        return toGymResponses(clientMembershipRepository.findByGymId(gymId));
    }

    /** Whose profile the gym may open is asked once for the whole list. */
    private List<GymMembershipPurchaseResponse> toGymResponses(List<ClientMembership> memberships) {
        var reachable = clientContact.reachable(memberships.stream().map(m -> m.getClient().getId()).toList());
        return memberships.stream().map(m -> toGymResponse(m, reachable)).toList();
    }

    private GymMembershipPurchaseResponse toGymResponse(ClientMembership m, java.util.Set<Long> reachable) {
        return new GymMembershipPurchaseResponse(
                m.getId(),
                m.getClient().getId(),
                m.getClient().getUser().getFullName(),
                m.getMembershipTier().getId(),
                m.getMembershipTier().getName(),
                m.getStartsAt(),
                m.getExpiresAt(),
                m.getPricePaid(),
                m.getPurchasedAt(),
                reachable.contains(m.getClient().getId())
        );
    }

    private ClientMembershipResponse toResponse(ClientMembership m) {
        return new ClientMembershipResponse(
                m.getId(),
                m.getMembershipTier().getId(),
                m.getMembershipTier().getName(),
                m.getGym().getId(),
                m.getGym().getBusinessName(),
                m.getStartsAt(),
                m.getExpiresAt(),
                m.getPricePaid(),
                m.getPurchasedAt(),
                m.getPaymentMethod() != null ? m.getPaymentMethod().name() : null,
                m.getPaymentConfirmationStatus().name(),
                Boolean.TRUE.equals(m.getMembershipTier().getIncludesClasses())
        );
    }
}
