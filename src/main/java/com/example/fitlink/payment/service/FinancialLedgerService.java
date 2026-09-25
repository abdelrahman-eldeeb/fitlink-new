package com.example.fitlink.payment.service;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.payment.model.*;
import com.example.fitlink.payment.repository.FinancialTransactionRepository;
import com.example.fitlink.user.model.CoachProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * The only writer of {@code financial_transactions} (phase_br): one row per
 * movement of money, written by whoever moves the balance, in the same
 * transaction, so a balance never moves without its record.
 *
 * <p>Called from the three places money moves:
 * <ul>
 *   <li>PaymentServiceImpl's record methods and ClientMembershipServiceImpl —
 *       the client's payment ({@link #clientPayment}, {@link #membershipPayment});</li>
 *   <li>PaymentServiceImpl's share release and QrPayoutService's membership
 *       send — admin to coach / gym ({@link #payout}, {@link #membershipPayout});</li>
 *   <li>PaymentServiceImpl.reverseSplit, which every session/class/package
 *       refund goes through, and the membership dispute refund
 *       ({@link #refund}, {@link #membershipRefund}).</li>
 * </ul>
 *
 * <p>Joins the caller's transaction ({@code MANDATORY}): a ledger row with no
 * balance change around it would be the very drift this exists to prevent.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class FinancialLedgerService {

    private final FinancialTransactionRepository repository;

    /** The client's payment for a session, class place or package. Once per
     *  payment: a cash payment reaches recording from three places. */
    public void clientPayment(Payment payment, String paymentMethod) {
        if (payment == null || payment.getId() == null || isNothing(payment.getAmount())) return;
        if (repository.existsByPaymentIdAndType(payment.getId(), FinancialTransactionType.CLIENT_PAYMENT)) return;
        FinancialTransaction row = base(payment, FinancialTransactionType.CLIENT_PAYMENT, payment.getAmount(),
                "PAY", "CLIENT_PAYMENT");
        row.setCoachAmount(payment.getCoachPayoutAmount());
        row.setGymAmount(payment.getGymPayoutAmount());
        row.setPaymentMethod(paymentMethod);
        row.setSettlementStatus(payment.getSettlementStatus());
        insert(row);
    }

    /**
     * Admin credit to a coach or a gym: one share of a held payment. At most one
     * per share — the unique index {@code uq_ft_payment_payout} refuses a second,
     * which rolls the whole send back.
     */
    public void payout(Payment payment, FinancialTransactionType type, BigDecimal amount,
                       CoachProfile coach, Gym gym) {
        if (type != FinancialTransactionType.COACH_PAYOUT && type != FinancialTransactionType.GYM_PAYOUT) {
            throw new IllegalArgumentException("Not a payout: " + type);
        }
        if (isNothing(amount)) return;
        FinancialTransaction row = base(payment, type, amount, "PO", "ADMIN_SEND");
        row.setCoachProfileId(type == FinancialTransactionType.COACH_PAYOUT && coach != null ? coach.getId() : null);
        row.setGymId(type == FinancialTransactionType.GYM_PAYOUT && gym != null ? gym.getId() : null);
        if (type == FinancialTransactionType.COACH_PAYOUT) row.setCoachAmount(amount);
        else row.setGymAmount(amount);
        insert(row);
    }

    /** Money back to the client, with how much came off each share. Returns the
     *  row's reference (null when nothing was refunded). */
    public String refund(Payment payment, BigDecimal clientRefund, BigDecimal coachShare, BigDecimal gymShare,
                       CoachProfile coach, Gym gym) {
        if (isNothing(clientRefund)) return null;
        FinancialTransaction row = base(payment, FinancialTransactionType.CLIENT_REFUND, clientRefund,
                "RF", actorRole() + "_REFUND");
        row.setCoachAmount(coachShare);
        row.setGymAmount(gymShare);
        row.setCoachProfileId(coach == null ? null : coach.getId());
        row.setGymId(gym == null ? null : gym.getId());
        row.setSettlementStatus(payment.getSettlementStatus());
        return insert(row).getReference();
    }

    public void membershipPayment(ClientMembership membership) {
        if (membership == null || membership.getId() == null || isNothing(membership.getPricePaid())) return;
        if (repository.existsByClientMembershipIdAndType(membership.getId(),
                FinancialTransactionType.CLIENT_PAYMENT)) return;
        FinancialTransaction row = membershipBase(membership, FinancialTransactionType.CLIENT_PAYMENT,
                membership.getPricePaid(), "PAY", "CLIENT_PAYMENT");
        row.setGymAmount(membership.getPricePaid());
        row.setPaymentMethod(membership.getPaymentMethod() == null ? null : membership.getPaymentMethod().name());
        row.setSettlementStatus(membership.getSettlementStatus());
        insert(row);
    }

    /** Admin credit to the gym for a membership — once (uq_ft_membership_once). */
    public void membershipPayout(ClientMembership membership, BigDecimal amount) {
        if (isNothing(amount)) return;
        FinancialTransaction row = membershipBase(membership, FinancialTransactionType.GYM_PAYOUT, amount,
                "PO", "ADMIN_SEND");
        row.setGymAmount(amount);
        insert(row);
    }

    public String membershipRefund(ClientMembership membership, BigDecimal amount) {
        if (isNothing(amount)) return null;
        FinancialTransaction row = membershipBase(membership, FinancialTransactionType.CLIENT_REFUND, amount,
                "RF", actorRole() + "_REFUND");
        row.setGymAmount(amount);
        row.setSettlementStatus(membership.getSettlementStatus());
        return insert(row).getReference();
    }

    /** A client's card purchase of Tokens (phase_bu) — once per purchase
     *  (uq_ft_token_purchase_once). The money is held against the Tokens and
     *  reaches admin credit only as the CLIENT_PAYMENT of what they buy. */
    public void tokenPurchase(com.example.fitlink.token.model.TokenPurchase purchase) {
        if (purchase == null || purchase.getId() == null || isNothing(purchase.getPriceEgp())) return;
        LocalDateTime now = LocalDateTime.now();
        insert(FinancialTransaction.builder()
                .type(FinancialTransactionType.TOKEN_PURCHASE)
                .status(PaymentStatus.COMPLETED)
                .sourceType(FinancialSourceType.TOKENS)
                .amount(purchase.getPriceEgp())
                .reason("TOKEN_PURCHASE")
                .paymentMethod("VISA")
                .tokenPurchaseId(purchase.getId())
                .clientProfileId(purchase.getClientProfileId())
                .initiatedByUserId(actorUserId())
                .reference(reference("PAY"))
                .paymentReference(purchase.getProviderReference())
                .createdAt(now)
                .completedAt(now)
                .build());
    }

    // ── building a row ──────────────────────────────────────────────────────

    private FinancialTransaction base(Payment payment, FinancialTransactionType type, BigDecimal amount,
                                      String prefix, String reason) {
        LocalDateTime now = LocalDateTime.now();
        FinancialSourceType source = payment.getBooking() != null ? FinancialSourceType.BOOKING
                : payment.getClassRegistration() != null ? FinancialSourceType.CLASS
                : FinancialSourceType.PACKAGE;
        return FinancialTransaction.builder()
                .type(type)
                .status(PaymentStatus.COMPLETED)
                .sourceType(source)
                .amount(amount)
                .reason(reason)
                .paymentId(payment.getId())
                .bookingId(payment.getBooking() == null ? null : payment.getBooking().getId())
                .classRegistrationId(payment.getClassRegistration() == null ? null
                        : payment.getClassRegistration().getId())
                .clientPackageId(payment.getClientPackage() == null ? null : payment.getClientPackage().getId())
                .clientProfileId(payment.getClient() == null ? null : payment.getClient().getId())
                .initiatedByUserId(actorUserId())
                .reference(reference(prefix))
                .paymentReference(payment.getPaymobTransactionId())
                .createdAt(now)
                .completedAt(now)
                .build();
    }

    private FinancialTransaction membershipBase(ClientMembership m, FinancialTransactionType type,
                                                BigDecimal amount, String prefix, String reason) {
        LocalDateTime now = LocalDateTime.now();
        return FinancialTransaction.builder()
                .type(type)
                .status(PaymentStatus.COMPLETED)
                .sourceType(FinancialSourceType.MEMBERSHIP)
                .amount(amount)
                .reason(reason)
                .clientMembershipId(m.getId())
                .clientProfileId(m.getClient() == null ? null : m.getClient().getId())
                .gymId(m.getGym() == null ? null : m.getGym().getId())
                .initiatedByUserId(actorUserId())
                .reference(reference(prefix))
                .createdAt(now)
                .completedAt(now)
                .build();
    }

    /**
     * Flushed at once, so a duplicate payout fails here — inside the send — and
     * not at commit, after the balance was already moved in memory.
     */
    private FinancialTransaction insert(FinancialTransaction row) {
        try {
            return repository.saveAndFlush(row);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("This money has already been sent.");
        }
    }

    private static String reference(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
    }

    /** Who pressed the button. Null for a scheduled job, which has nobody. */
    public static Long actorUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof AuthenticatedUser me ? me.userId() : null;
    }

    private static String actorRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser me && me.role() != null) {
            return switch (me.role()) {
                case ADMIN -> "ADMIN";
                case CLIENT -> "CLIENT";
                case COACH -> "COACH";
                default -> "GYM";
            };
        }
        return "SYSTEM";
    }

    private static boolean isNothing(BigDecimal v) {
        return v == null || v.signum() <= 0;
    }
}
