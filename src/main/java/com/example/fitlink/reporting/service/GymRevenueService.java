package com.example.fitlink.reporting.service;

import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.payment.model.Payment;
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
import java.util.List;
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
         */
        List<ClientMembership> memberships = clientMembershipRepository.findByGymId(gymId).stream()
                .filter(m -> m.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED)
                .filter(m -> !m.getPurchasedAt().isBefore(since))
                .toList();
        BigDecimal membershipRevenue = memberships.stream()
                .map(ClientMembership::getPricePaid).reduce(BigDecimal.ZERO, BigDecimal::add);

        /*
         * The gym's share of its classes, not the full ticket price: a class
         * run by an assigned coach owes that coach their agreed percentage, so
         * only the remainder is the gym's. Read off the payment rows rather
         * than the registrations, which is also what keeps cancelled and
         * membership-covered places out — neither produces one.
         */
        List<Payment> classPayments = paymentRepository.findCompletedClassPaymentsByGymIdSince(gymId, since);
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
        List<Payment> gymPayouts = new ArrayList<>(paymentRepository.findCompletedByGymIdSince(gymId, since));
        gymPayouts.addAll(paymentRepository.findCompletedPackagePaymentsByGymIdSince(gymId, since));
        BigDecimal coachRevenueShare = gymPayouts.stream()
                .map(Payment::getGymPayoutAmount).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal total = membershipRevenue.add(classRevenue).add(penaltyReceipts).add(coachRevenueShare);

        List<TrendBucketUtil.Entry> entries = new ArrayList<>();
        memberships.forEach(m -> entries.add(new TrendBucketUtil.Entry(m.getPurchasedAt(), m.getPricePaid())));
        classPayments.forEach(p -> {
            if (p.getGymPayoutAmount() != null) entries.add(new TrendBucketUtil.Entry(p.getPaidAt(), p.getGymPayoutAmount()));
        });
        penalties.forEach(p -> entries.add(new TrendBucketUtil.Entry(p.getPaidAt(), p.getAmount())));
        gymPayouts.forEach(p -> {
            if (p.getGymPayoutAmount() != null) entries.add(new TrendBucketUtil.Entry(p.getPaidAt(), p.getGymPayoutAmount()));
        });
        List<TrendPoint> trend = TrendBucketUtil.bucket(period, entries);

        return new GymRevenueResponse(membershipRevenue, classRevenue, penaltyReceipts, coachRevenueShare, total, trend);
    }
}
