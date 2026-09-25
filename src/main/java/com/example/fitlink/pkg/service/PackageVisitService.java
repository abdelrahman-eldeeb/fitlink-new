package com.example.fitlink.pkg.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingLifecycleStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.pkg.dto.PackageDtos.PackageUsageEntry;
import com.example.fitlink.pkg.dto.PackageDtos.PackageUsageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.PackageVisitResponse;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.model.PackageVisit;
import com.example.fitlink.pkg.model.PackageVisitStatus;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.pkg.repository.PackageVisitRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Walk-ins on a package pass, and the history a client sees of a package
 * (phase_bs, owner brief 2026-09-25).
 *
 * <p>A pass scan is attendance, never a session. On a session-count package the
 * visit waits, holding one session, until the package's coach completes it —
 * which takes the session — or says it didn't happen. On a time-based package
 * the visit is the attendance record behind its points, and nothing waits.
 */
@Service
@RequiredArgsConstructor
public class PackageVisitService {

    private final PackageVisitRepository visitRepository;
    private final ClientPackageRepository clientPackageRepository;
    private final ClientPackageService clientPackageService;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    /** Called by QrSettlementService in the scan's transaction. One visit per code. */
    @Transactional
    public PackageVisit recordScan(ClientPackage cp, Long credentialId, User scannedBy, int pointsAwarded) {
        return visitRepository.save(PackageVisit.builder()
                .clientPackage(cp)
                .coach(cp.getCoach())
                .qrCredentialId(credentialId)
                .scannedBy(scannedBy)
                .status(PackageVisitStatus.ATTENDED)
                .attendedAt(LocalDateTime.now())
                .pointsAwarded(pointsAwarded)
                .build());
    }

    /** The coach's "Visits to complete". */
    @Transactional(readOnly = true)
    public List<PackageVisitResponse> pendingForCoach(Long coachProfileId) {
        return visitRepository.findPendingForCoach(coachProfileId).stream().map(PackageVisitService::toResponse).toList();
    }

    /**
     * The package's coach completes a walk-in: the session comes off now. Locked,
     * so two taps take one session; only this visit's coach may — anyone else's
     * visit is "not found", as OwnershipGuard answers.
     */
    @Transactional
    public PackageVisitResponse complete(Long coachProfileId, Long visitId, Long userId) {
        PackageVisit visit = ownVisit(coachProfileId, visitId);
        if (visit.getStatus() == PackageVisitStatus.COMPLETED) return toResponse(visit);
        if (visit.getStatus() == PackageVisitStatus.CANCELLED) {
            throw new ConflictException("This visit was marked as not happened.");
        }
        ClientPackage cp = visit.getClientPackage();
        boolean sessionCount = cp.getSessionsRemaining() != null;
        if (!sessionCount) {
            throw new ConflictException("A time-based package has no sessions to complete — the scan recorded the visit.");
        }
        visit.setStatus(PackageVisitStatus.COMPLETED);
        visit.setCompletedAt(LocalDateTime.now());
        visit.setCompletedBy(userRepository.getReferenceById(userId));
        visit.setSessionUsed(true);
        visitRepository.saveAndFlush(visit);
        clientPackageService.consumeSessionIfApplicable(cp.getId());
        notificationService.notify(cp.getClient().getUser().getId(), "Package session used",
                "Your visit on " + visit.getAttendedAt().toLocalDate() + " was completed. \""
                        + cp.getCoachPackage().getName() + "\" now has " + cp.getSessionsRemaining()
                        + " session(s) left.",
                "package.visitCompleted", Map.of("package", String.valueOf(cp.getCoachPackage().getName()),
                        "date", String.valueOf(visit.getAttendedAt().toLocalDate()),
                        "count", String.valueOf(cp.getSessionsRemaining())));
        return toResponse(visit);
    }

    /** "Didn't happen": the visit stops holding a session, and takes none. */
    @Transactional
    public PackageVisitResponse cancel(Long coachProfileId, Long visitId) {
        PackageVisit visit = ownVisit(coachProfileId, visitId);
        if (visit.getStatus() == PackageVisitStatus.CANCELLED) return toResponse(visit);
        if (visit.getStatus() == PackageVisitStatus.COMPLETED) {
            throw new ConflictException("This visit was already completed.");
        }
        visit.setStatus(PackageVisitStatus.CANCELLED);
        visit.setCancelledAt(LocalDateTime.now());
        visitRepository.saveAndFlush(visit);
        return toResponse(visit);
    }

    /** Brief §40: dates, sessions bought / used / left / held, visits, points, history. */
    @Transactional(readOnly = true)
    public PackageUsageResponse usage(Long clientProfileId, Long clientPackageId) {
        ClientPackage cp = clientPackageRepository.findById(clientPackageId)
                .filter(p -> p.getClient() != null && p.getClient().getId().equals(clientProfileId))
                .orElseThrow(() -> new ResourceNotFoundException("Client package not found: " + clientPackageId));
        LocalDateTime now = LocalDateTime.now();
        List<PackageUsageEntry> history = new ArrayList<>();
        int attended = 0;
        for (Booking b : bookingRepository.findByClientPackageIdOrderByScheduledStartDesc(clientPackageId)) {
            if (b.isExternal()) continue;
            BookingLifecycleStatus lifecycle = BookingLifecycleStatus.of(b, now);
            boolean wasAttended = b.getAttendedAt() != null;
            if (wasAttended) attended++;
            history.add(new PackageUsageEntry("BOOKING", b.getId(), b.getScheduledStart(), lifecycle.name(),
                    wasAttended, b.getPackageSessionUsedAt() != null
                            || Boolean.TRUE.equals(b.getPackageSessionForfeited()), null));
        }
        int points = 0;
        for (PackageVisit v : visitRepository.findByClientPackageIdOrderByAttendedAtDesc(clientPackageId)) {
            if (v.getStatus() != PackageVisitStatus.CANCELLED) attended++;
            points += v.getPointsAwarded() == null ? 0 : v.getPointsAwarded();
            history.add(new PackageUsageEntry("VISIT", v.getId(), v.getAttendedAt(), v.getStatus().name(),
                    v.getStatus() != PackageVisitStatus.CANCELLED, Boolean.TRUE.equals(v.getSessionUsed()),
                    v.getPointsAwarded()));
        }
        history.sort(Comparator.comparing(PackageUsageEntry::at, Comparator.nullsLast(Comparator.reverseOrder())));
        Integer left = cp.getSessionsRemaining();
        Integer bought = left == null ? null : cp.getCoachPackage().getSessionCount();
        Long daysLeft = cp.getExpiresAt() == null ? null
                : Math.max(0, Duration.between(now, cp.getExpiresAt()).toDays());
        return new PackageUsageResponse(cp.getId(), cp.getCoachPackage().getName(),
                cp.getCoachPackage().getPackageType().name(), cp.getPurchasedAt(), cp.getExpiresAt(), daysLeft,
                bought, bought == null ? null : Math.max(0, bought - left), left,
                left == null ? null : (int) clientPackageService.reservedSessions(cp.getId()),
                attended, points, history);
    }

    private PackageVisit ownVisit(Long coachProfileId, Long visitId) {
        return visitRepository.findByIdForUpdate(visitId)
                .filter(v -> v.getCoach() != null && v.getCoach().getId().equals(coachProfileId))
                .orElseThrow(() -> new ResourceNotFoundException("Visit not found: " + visitId));
    }

    private static PackageVisitResponse toResponse(PackageVisit v) {
        ClientPackage cp = v.getClientPackage();
        return new PackageVisitResponse(v.getId(), cp.getId(), cp.getCoachPackage().getName(),
                cp.getCoachPackage().getPackageType().name(), cp.getClient().getId(),
                cp.getClient().getUser().getFullName(), v.getStatus().name(), v.getAttendedAt(), v.getCompletedAt(),
                v.getSessionUsed(), v.getPointsAwarded(),
                v.getStatus() == PackageVisitStatus.ATTENDED && cp.getSessionsRemaining() != null);
    }
}
