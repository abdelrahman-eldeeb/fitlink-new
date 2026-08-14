package com.example.fitlink.reporting.service;

import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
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
 *  package sales, for a selectable time window. */
@Service
@RequiredArgsConstructor
public class CoachEarningsService {

    private final PaymentRepository paymentRepository;
    private final ClientPackageRepository clientPackageRepository;

    @Transactional(readOnly = true)
    public CoachEarningsResponse getEarnings(Long coachProfileId, ReportPeriod period) {
        List<Payment> payments = paymentRepository.findCompletedByCoachIdSince(coachProfileId, period.since());

        // A cash package is PENDING until the coach (or their gym) confirms they
        // were paid, so it isn't earnings yet — and REJECTED means the money
        // never came. Either way it can't be counted the moment it's bought.
        List<ClientPackage> packages = clientPackageRepository
                .findByCoachIdSince(coachProfileId, period.since()).stream()
                .filter(p -> p.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED)
                .toList();

        BigDecimal sessionEarnings = payments.stream()
                .map(Payment::getCoachPayoutAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal packageEarnings = packages.stream()
                .map(ClientPackage::getPricePaid).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<TrendBucketUtil.Entry> entries = new ArrayList<>();
        payments.forEach(p -> entries.add(new TrendBucketUtil.Entry(p.getPaidAt(), p.getCoachPayoutAmount())));
        packages.forEach(p -> entries.add(new TrendBucketUtil.Entry(p.getPurchasedAt(), p.getPricePaid())));
        List<TrendPoint> trend = TrendBucketUtil.bucket(period, entries);

        return new CoachEarningsResponse(
                sessionEarnings, packageEarnings, sessionEarnings.add(packageEarnings),
                payments.size(), packages.size(), trend
        );
    }
}
