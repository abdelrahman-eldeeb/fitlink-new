package com.example.fitlink.pkg.service;

import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.pkg.dto.PackageDtos.ClientPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.CoachPackageClientResponse;
import com.example.fitlink.pkg.dto.PackageDtos.PurchasePackageRequest;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.model.CoachPackage;
import com.example.fitlink.pkg.model.PackageType;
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
    private final PromoRedemptionService  promoRedemptionService;

    @Override
    @Transactional
    public ClientPackageResponse purchase(PurchasePackageRequest request) {
        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + request.clientProfileId()));
        CoachPackage coachPackage = coachPackageRepository.findById(request.coachPackageId())
                .orElseThrow(() -> new ResourceNotFoundException("Package not found: " + request.coachPackageId()));

        if (!Boolean.TRUE.equals(coachPackage.getIsActive())) {
            throw new ConflictException("This package is no longer available.");
        }

        // A client can only have one active package per coach at a time —
        // owning ANY active package with this coach blocks buying another.
        if (hasActivePackageWithCoach(client.getId(), coachPackage.getCoach().getId())) {
            throw new ConflictException("You already have an active package with this coach.");
        }

        ClientPackage saved = clientPackageRepository.save(ClientPackage.builder()
                .client(client)
                .coachPackage(coachPackage)
                .coach(coachPackage.getCoach())
                .sessionsRemaining(coachPackage.getPackageType() == PackageType.SESSION_COUNT
                        ? coachPackage.getSessionCount() : null)
                .expiresAt(coachPackage.getPackageType() == PackageType.TIME_BASED
                        ? LocalDateTime.now().plusDays(coachPackage.getDurationDays()) : null)
                .pricePaid(coachPackage.getPrice())
                .coachAssignmentPending(Boolean.TRUE.equals(request.randomCoach()))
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

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientPackageResponse> listForClient(Long clientProfileId) {
        return clientPackageRepository.findByClientId(clientProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ClientPackage requireValidCredit(Long clientPackageId, boolean sessionIsOnline) {
        ClientPackage cp = findClientPackage(clientPackageId);

        boolean packageIsOnline = Boolean.TRUE.equals(cp.getCoachPackage().getIsOnline());
        if (packageIsOnline != sessionIsOnline) {
            throw new ConflictException(sessionIsOnline
                    ? "This package is only valid for in-person sessions."
                    : "This package is only valid for online sessions.");
        }
        if (cp.getExpiresAt() != null && cp.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ConflictException("This package has expired.");
        }
        if (cp.getSessionsRemaining() != null) {
            long reserved = bookingRepository.countConfirmedByClientPackageId(clientPackageId);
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
        return clientPackageRepository.findByCoachId(coachProfileId).stream().map(p -> new CoachPackageClientResponse(
                p.getId(),
                p.getClient().getId(),
                p.getClient().getUser().getFullName(),
                p.getCoachPackage().getId(),
                p.getCoachPackage().getName(),
                p.getCoachPackage().getPackageType().name(),
                p.getSessionsRemaining(),
                p.getExpiresAt(),
                p.getPurchasedAt()
        )).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasActivePackageWithCoach(Long clientId, Long coachId) {
        LocalDateTime now = LocalDateTime.now();
        return clientPackageRepository.findByClientIdAndCoachId(clientId, coachId).stream()
                .anyMatch(p -> {
                    boolean notExpired = p.getExpiresAt() == null || p.getExpiresAt().isAfter(now);
                    boolean hasSessionsLeft = p.getSessionsRemaining() == null
                            || p.getSessionsRemaining() - bookingRepository.countConfirmedByClientPackageId(p.getId()) > 0;
                    return notExpired && hasSessionsLeft;
                });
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
        Integer effectiveRemaining = sessionsRemaining != null
                ? (int) Math.max(0, sessionsRemaining - bookingRepository.countConfirmedByClientPackageId(p.getId()))
                : null;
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
                p.getCoachPackage().getIsOnline(),
                p.getCoachAssignmentPending()
        );
    }
}
