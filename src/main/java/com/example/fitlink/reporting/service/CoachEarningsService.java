package com.example.fitlink.reporting.service;

import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.reporting.dto.ReportingDtos.CoachEarningsResponse;
import com.example.fitlink.reporting.dto.ReportingDtos.TrendPoint;
import com.example.fitlink.reporting.model.ReportPeriod;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** US-29a — a coach's earnings, broken down by direct session payments vs.
 *  package sales, for a selectable time window. Both lines are the coach's
 *  own share: an affiliated coach's figures are already net of their gym's
 *  agreed cut, not the sticker price the client paid.
 *
 *  <p>Earnings are money in the coach's credit. A card or credit payment still
 *  HELD in admin credit is not counted until admin sends it, and is then
 *  counted on the day it arrived (owner decision 2026-09-17) — the Earnings
 *  screen shows the held money separately, as waiting to be paid out. */
@Service
@RequiredArgsConstructor
public class CoachEarningsService {

    private final PaymentRepository paymentRepository;

    @Transactional(readOnly = true)
    public CoachEarningsResponse getEarnings(Long coachProfileId, ReportPeriod period) {
        List<Payment> payments = paymentRepository.findCreditedSessionPaymentsByCoachIdSince(coachProfileId, period.since());

        // Read off the payment rather than the package's sticker price: an
        // affiliated coach only keeps their agreed share of a package, the same
        // way they only keep a share of a session. A payment row exists only
        // once the money is real — a cash package is PENDING until the coach or
        // their gym confirms it arrived, and REJECTED means it never did.
        List<Payment> packagePayments = paymentRepository
                .findCreditedPackagePaymentsByCoachIdSince(coachProfileId, period.since());

        // Classes the gym staffed them onto. The share is the coach's cut of
        // the ticket, not the whole of it — the class is the gym's.
        List<Payment> classPayments = paymentRepository
                .findCreditedClassPaymentsByCoachIdSince(coachProfileId, period.since());

        BigDecimal sessionEarnings = payments.stream()
                .map(Payment::getCoachPayoutAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal packageEarnings = packagePayments.stream()
                .map(Payment::getCoachPayoutAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal classEarnings = classPayments.stream()
                .map(Payment::getCoachPayoutAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<TrendBucketUtil.Entry> entries = new ArrayList<>();
        payments.forEach(p -> entries.add(new TrendBucketUtil.Entry(creditedAt(p), p.getCoachPayoutAmount())));
        packagePayments.forEach(p -> entries.add(new TrendBucketUtil.Entry(creditedAt(p), p.getCoachPayoutAmount())));
        classPayments.forEach(p -> entries.add(new TrendBucketUtil.Entry(creditedAt(p), p.getCoachPayoutAmount())));
        List<TrendPoint> trend = TrendBucketUtil.bucket(period, entries);

        return new CoachEarningsResponse(
                sessionEarnings, packageEarnings, classEarnings,
                sessionEarnings.add(packageEarnings).add(classEarnings),
                payments.size(), packagePayments.size(), classPayments.size(), trend
        );
    }

    /** When the coach's share reached the coach's credit: sent on its own
     *  (phase_ba), the release, or the payment itself for money that never
     *  waited in admin credit. */
    static java.time.LocalDateTime creditedAt(Payment p) {
        if (p.getCoachReleasedAt() != null) return p.getCoachReleasedAt();
        return p.getReleasedAt() != null ? p.getReleasedAt() : p.getPaidAt();
    }

    /** The same for the gym's share of a payment. */
    static java.time.LocalDateTime gymCreditedAt(Payment p) {
        if (p.getGymReleasedAt() != null) return p.getGymReleasedAt();
        return p.getReleasedAt() != null ? p.getReleasedAt() : p.getPaidAt();
    }
}
