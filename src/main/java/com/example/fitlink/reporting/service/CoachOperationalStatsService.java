package com.example.fitlink.reporting.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.reporting.dto.ReportingDtos.CoachOperationalStatsResponse;
import com.example.fitlink.reporting.model.ReportPeriod;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** US-29b — booking history, cancellation rate, and client roster for a coach. */
@Service
@RequiredArgsConstructor
public class CoachOperationalStatsService {

    private final BookingRepository bookingRepository;
    private final ClientPackageRepository clientPackageRepository;

    @Transactional(readOnly = true)
    public CoachOperationalStatsResponse getStats(Long coachProfileId, ReportPeriod period) {
        List<Booking> periodBookings = bookingRepository.findByCoachIdSince(coachProfileId, period.since());
        int total = periodBookings.size();
        int completed = (int) periodBookings.stream().filter(b -> b.getStatus() == BookingStatus.COMPLETED).count();
        int cancelled = (int) periodBookings.stream().filter(b -> b.getStatus() == BookingStatus.CANCELLED).count();
        double cancellationRate = total == 0 ? 0.0 : round1(cancelled * 100.0 / total);

        // Roster is a running total, not period-scoped - "everyone I've ever
        // had a booking with," same spirit as the existing My Clients page.
        List<Booking> allBookings = bookingRepository.findByCoachIdOrderByScheduledStartDesc(coachProfileId);
        Set<Long> rosterClientIds = allBookings.stream().map(b -> b.getClient().getId()).collect(Collectors.toSet());

        // "Active" mirrors the frontend's existing isPackagePending() rule:
        // not expired and not exhausted.
        LocalDateTime now = LocalDateTime.now();
        List<ClientPackage> allPackages = clientPackageRepository.findByCoachId(coachProfileId);
        Set<Long> activeClientIds = allPackages.stream()
                .filter(p -> (p.getExpiresAt() == null || p.getExpiresAt().isAfter(now))
                        && (p.getSessionsRemaining() == null || p.getSessionsRemaining() > 0))
                .map(p -> p.getClient().getId())
                .collect(Collectors.toSet());

        return new CoachOperationalStatsResponse(
                total, completed, cancelled, cancellationRate,
                rosterClientIds.size(), activeClientIds.size()
        );
    }

    private double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
