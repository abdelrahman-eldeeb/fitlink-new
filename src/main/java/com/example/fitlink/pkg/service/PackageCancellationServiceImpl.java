package com.example.fitlink.pkg.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.common.util.CancellationWindow;
import com.example.fitlink.pkg.dto.PackageDtos.PackageCancellationDecisionResponse;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.model.PackageCancellationDecision;
import com.example.fitlink.pkg.model.PackageCancellationDecision.CancellationDecision;
import com.example.fitlink.pkg.repository.PackageCancellationDecisionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** US-16b. */
@Service
@RequiredArgsConstructor
public class PackageCancellationServiceImpl implements PackageCancellationService {

    private final PackageCancellationDecisionRepository decisionRepository;
    private final ClientPackageService clientPackageService;
    private final NotificationService notificationService;

    @Override
    @Transactional
    public void createPendingDecisionIfApplicable(Booking booking) {
        ClientPackage clientPackage = booking.getClientPackage();
        if (clientPackage == null) return;
        if (!CancellationWindow.isWithinPackageWindow(booking.getScheduledStart())) return;

        decisionRepository.save(PackageCancellationDecision.builder()
                .booking(booking)
                .clientPackage(clientPackage)
                .coach(booking.getCoach())
                .build());

        notificationService.notify(booking.getCoach().getUser().getId(), "Package session cancelled late",
                "A client cancelled a package-paid session within "
                        + CancellationWindow.PACKAGE_WINDOW_HOURS + " hours of the start time. "
                        + "Decide whether to return the session credit or let it be consumed.",
                "package.sessionCancelledLate", java.util.Map.of());
    }

    @Override
    @Transactional(readOnly = true)
    public List<PackageCancellationDecisionResponse> listPendingForCoach(Long coachProfileId) {
        return decisionRepository.findPendingByCoachId(coachProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public PackageCancellationDecisionResponse decide(Long decisionId, String decision) {
        PackageCancellationDecision d = decisionRepository.findById(decisionId)
                .orElseThrow(() -> new ResourceNotFoundException("Decision not found: " + decisionId));
        if (d.getDecision() != null) {
            throw new ConflictException("This cancellation has already been decided.");
        }

        // Booking-time only ever RESERVES a credit (see ClientPackageService.requireValidCredit) -
        // the actual decrement happens when the booking's code is scanned, which a session
        // cancelled before it started has normally not reached. So the credit is already intact:
        // RETURN is a no-op, and CONSUME is what needs to decrement it (the coach is choosing to
        // treat the late cancellation as a used session). A code scanned early and then cancelled
        // is no exception: cancelling handed that session back before this decision existed
        // (ClientPackageService.returnSessionIfScanned), so CONSUME takes exactly one either way.
        CancellationDecision parsed = CancellationDecision.valueOf(decision);
        if (parsed == CancellationDecision.CONSUME) {
            clientPackageService.consumeSessionIfApplicable(d.getClientPackage().getId());
        }
        d.setDecision(parsed);
        d.setDecidedAt(LocalDateTime.now());
        return toResponse(decisionRepository.save(d));
    }

    private PackageCancellationDecisionResponse toResponse(PackageCancellationDecision d) {
        return new PackageCancellationDecisionResponse(
                d.getId(),
                d.getBooking().getId(),
                d.getClientPackage().getId(),
                d.getBooking().getClient().getUser().getFullName(),
                d.getDecision() != null ? d.getDecision().name() : null,
                d.getCreatedAt()
        );
    }
}
