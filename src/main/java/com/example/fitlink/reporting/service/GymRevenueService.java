package com.example.fitlink.reporting.service;

import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.repository.DisputeRepository;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.penalty.model.PenaltyCharge;
import com.example.fitlink.penalty.repository.PenaltyChargeRepository;
import com.example.fitlink.reporting.dto.ReportingDtos.GymRevenueResponse;
import com.example.fitlink.reporting.dto.ReportingDtos.TrendPoint;
import com.example.fitlink.reporting.model.ReportPeriod;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.service.ClassRegistrationServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** US-30a — a gym's revenue broken down by memberships, classes, and
 *  collected penalty receipts, plus its cut of what its affiliated coaches
 *  sell, sessions and packages alike (not one of the three named categories
 *  in the story, but real money the gym receives, so it's surfaced as a
 *  fourth line). */
@Service
@RequiredArgsConstructor
public class GymRevenueService {

    private final ClientMembershipRepository clientMembershipRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final PenaltyChargeRepository penaltyChargeRepository;
    private final PaymentRepository paymentRepository;
    private final DisputeRepository disputeRepository;

    @Transactional(readOnly = true)
    public GymRevenueResponse getRevenue(Long gymId, ReportPeriod period) {
        LocalDateTime since = period.since();

        /*
         * Only money that actually arrived is revenue.
         *
         * A cash purchase is PENDING until whoever took the money says they were
         * handed it, so counting it on creation books income that may never turn
         * up — and REJECTED means it never did. Neither is lost: a rejected cash
         * payment is charged back to the client as a penalty, which lands in
         * penaltyReceipts below once collected.
         *
         * The same goes for card and credit money held in admin credit: it is
         * the gym's once admin sends it, and is counted on that day (owner
         * decision 2026-09-17). Until then Revenue shows it as waiting.
         */
        List<ClientMembership> memberships = clientMembershipRepository.findByGymId(gymId).stream()
                .filter(m -> m.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED)
                // Held in admin credit until admin sends it — not the gym's yet.
                .filter(m -> m.getSettlementStatus() != SettlementStatus.HELD)
                .filter(m -> !creditedAt(m).isBefore(since))
                .toList();
        // Net of any dispute refund. A session, class or package refund takes
        // its share out of the payment's split columns, which the lines below
        // read; a membership has no payment row, so its fee would otherwise
        // count in full after part of it went back to the client.
        Map<Long, BigDecimal> refunded = refundedByMembership(disputeRepository.findMembershipRefundsByGymId(gymId));
        BigDecimal membershipRevenue = memberships.stream()
                .map(m -> netOfRefund(m, refunded)).reduce(BigDecimal.ZERO, BigDecimal::add);

        /*
         * The gym's share of its classes, not the full ticket price: a class
         * run by an assigned coach owes that coach their agreed percentage, so
         * only the remainder is the gym's. Read off the payment rows rather
         * than the registrations, which is also what keeps cancelled and
         * membership-covered places out — neither produces one.
         */
        List<Payment> classPayments = paymentRepository.findCreditedClassPaymentsByGymIdSince(gymId, since);
        BigDecimal classRevenue = classPayments.stream()
                .map(Payment::getGymPayoutAmount).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<PenaltyCharge> penalties = penaltyChargeRepository.findPaidByGymIdSince(gymId, since);
        BigDecimal penaltyReceipts = penalties.stream()
                .map(PenaltyCharge::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        // The gym's agreed percentage of what its affiliated coaches sell —
        // whether the client paid per session or bought a package up front.
        // A package sold by an independent coach has a payment row too, but
        // with a null gym payout, so it contributes nothing here.
        List<Payment> gymPayouts = new ArrayList<>(paymentRepository.findCreditedSessionPaymentsByGymIdSince(gymId, since));
        gymPayouts.addAll(paymentRepository.findCreditedPackagePaymentsByGymIdSince(gymId, since));
        BigDecimal coachRevenueShare = gymPayouts.stream()
                .map(Payment::getGymPayoutAmount).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal total = membershipRevenue.add(classRevenue).add(penaltyReceipts).add(coachRevenueShare);

        List<TrendBucketUtil.Entry> entries = new ArrayList<>();
        memberships.forEach(m -> entries.add(new TrendBucketUtil.Entry(creditedAt(m), netOfRefund(m, refunded))));
        classPayments.forEach(p -> {
            if (p.getGymPayoutAmount() != null) entries.add(new TrendBucketUtil.Entry(CoachEarningsService.gymCreditedAt(p), p.getGymPayoutAmount()));
        });
        penalties.forEach(p -> entries.add(new TrendBucketUtil.Entry(p.getPaidAt(), p.getAmount())));
        gymPayouts.forEach(p -> {
            if (p.getGymPayoutAmount() != null) entries.add(new TrendBucketUtil.Entry(CoachEarningsService.gymCreditedAt(p), p.getGymPayoutAmount()));
        });
        List<TrendPoint> trend = TrendBucketUtil.bucket(period, entries);

        return new GymRevenueResponse(membershipRevenue, classRevenue, penaltyReceipts, coachRevenueShare, total, trend);
    }

    /** When a membership fee reached the gym's credit — see CoachEarningsService.creditedAt. */
    private static LocalDateTime creditedAt(ClientMembership m) {
        return m.getReleasedAt() != null ? m.getReleasedAt() : m.getPurchasedAt();
    }

    /** Membership id → what its dispute refunded. A refund granted before
     *  refunds carried an amount meant the whole fee (DisputeServiceImpl.redeem
     *  pays those out in full), so a null amount stands for all of it. */
    static Map<Long, BigDecimal> refundedByMembership(List<Dispute> refunds) {
        Map<Long, BigDecimal> byMembership = new HashMap<>();
        for (Dispute d : refunds) {
            ClientMembership m = d.getClientMembership();
            BigDecimal amount = d.getRefundAmount() != null ? d.getRefundAmount() : m.getPricePaid();
            byMembership.merge(m.getId(), amount == null ? BigDecimal.ZERO : amount, BigDecimal::add);
        }
        return byMembership;
    }

    /** What a membership fee is worth to the gym once refunds (dispute and admin) are taken off — never below zero. */
    static BigDecimal netOfRefund(ClientMembership m, Map<Long, BigDecimal> refunded) {
        BigDecimal paid = m.getPricePaid() == null ? BigDecimal.ZERO : m.getPricePaid();
        // Admin's Send to client (phase_bt) came out of the held fee: the gym
        // was only ever sent the rest.
        BigDecimal sentBack = m.getAdminRefundedAmount() == null ? BigDecimal.ZERO : m.getAdminRefundedAmount();
        return paid.subtract(refunded.getOrDefault(m.getId(), BigDecimal.ZERO)).subtract(sentBack)
                .max(BigDecimal.ZERO);
    }
}
