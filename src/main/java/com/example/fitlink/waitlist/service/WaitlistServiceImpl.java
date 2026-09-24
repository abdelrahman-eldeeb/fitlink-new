package com.example.fitlink.waitlist.service;

import jakarta.validation.Valid;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.event.SlotFreedEvent;
import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.schedule.event.ClassSpotFreedEvent;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.waitlist.model.WaitlistEntry;
import com.example.fitlink.waitlist.model.WaitlistStatus;
import com.example.fitlink.waitlist.model.WaitlistTargetType;
import com.example.fitlink.waitlist.repository.WaitlistEntryRepository;
import com.example.fitlink.common.notification.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Applies WAITING -> OFFERED transitions in a brand-new transaction.
 *  Must be a separate bean: it's invoked from an AFTER_COMMIT event
 *  listener, where the triggering transaction's resources are still bound
 *  to the thread, so REQUIRES_NEW is required to get a real, independently
 *  committed transaction rather than silently joining the stale one. */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
class WaitlistOfferWriter {

    private static final int OFFER_WINDOW_MINUTES = 30;

    private final WaitlistEntryRepository repo;
    private final NotificationService notificationService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void offerToAll(List<WaitlistEntry> waiting) {
        if (waiting.isEmpty()) return;
        LocalDateTime expiresAt = LocalDateTime.now().plusMinutes(OFFER_WINDOW_MINUTES);
        waiting.forEach(e -> { e.setStatus(WaitlistStatus.OFFERED); e.setOfferExpiresAt(expiresAt); });
        repo.saveAll(waiting);

        // Everyone waiting is offered at once and the first to confirm wins, so
        // the notification has to carry the deadline to be worth anything.
        waiting.forEach(e -> notificationService.notify(e.getClient().getUser().getId(),
                "A spot opened up",
                "A place you were waiting for is now available. You have "
                        + OFFER_WINDOW_MINUTES + " minutes to confirm it before the offer expires.",
                "waitlist.spotOpened", java.util.Map.of("minutes", String.valueOf(OFFER_WINDOW_MINUTES))));
    }
}

/** US-43a/US-43b — waitlists for fully-booked coach slots and full gym
 *  classes. When a cancellation frees the target, every WAITING entry for
 *  it is offered at once (30-minute window); whoever confirms first gets
 *  the spot and everyone else's offer is invalidated. */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
class WaitlistServiceImpl {

    private static final List<WaitlistStatus> ACTIVE_STATUSES = List.of(WaitlistStatus.WAITING, WaitlistStatus.OFFERED);

    private final WaitlistEntryRepository repo;
    private final NotificationService notificationService;
    private final ClientProfileRepository clientProfileRepository;
    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final ClassScheduleRepository classScheduleRepository;
    private final BookingService bookingService;
    private final ClassRegistrationService classRegistrationService;
    private final WaitlistOfferWriter offerWriter;
    private final com.example.fitlink.penalty.service.ClientDebtGuard clientDebtGuard;
    private final com.example.fitlink.schedule.service.ClassScheduleService classScheduleService;
    private final com.example.fitlink.schedule.repository.ClassRegistrationRepository classRegistrationRepository;

    // ── joining ────────────────────────────────────────────────────────────

    @Transactional
    WaitlistEntryResponse joinSlotWaitlist(Long slotId, Long clientProfileId) {
        AvailabilitySlot slot = availabilitySlotRepository.findById(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("Slot not found: " + slotId));
        // In person, not while the coach's gym is suspended — the booking it
        // would turn into is refused anyway.
        com.example.fitlink.common.util.SuspensionGate.requireSellable(slot);
        if (!Boolean.TRUE.equals(slot.getIsBooked())) {
            throw new ConflictException("This slot has an open spot — book it directly instead of waitlisting.");
        }
        ClientProfile client = findClient(clientProfileId);
        // A waitlist place turns into a booking; not while the client owes money.
        clientDebtGuard.requireNoDebt(clientProfileId);
        if (repo.findByClientIdAndAvailabilitySlotIdAndStatusIn(clientProfileId, slotId, ACTIVE_STATUSES).isPresent()) {
            throw new ConflictException("You're already on the waitlist for this slot.");
        }
        return toResponse(repo.save(WaitlistEntry.builder()
                .client(client).targetType(WaitlistTargetType.COACH_SLOT)
                .availabilitySlot(slot).status(WaitlistStatus.WAITING).build()));
    }

    @Transactional
    WaitlistEntryResponse joinClassWaitlist(Long classScheduleId, Long clientProfileId) {
        // Locked, so a join cannot slip in behind the no-coach cancellation
        // closing this waitlist (phase_bl).
        ClassSchedule classSchedule = classScheduleRepository.findByIdForUpdate(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class not found: " + classScheduleId));
        // Finished while waiting for a new coach: not found for an outsider.
        classScheduleService.requireOpenable(classSchedule);
        if (!Boolean.TRUE.equals(classSchedule.getIsActive())) {
            throw new ConflictException("This class was cancelled, so it has no waitlist.");
        }
        // A class waiting for a new coach takes no registrations, so its
        // waitlist is the way in, free places or not (owner decision
        // 2026-09-19). Nobody is offered anything until it has a coach again.
        boolean waitingForCoach = Boolean.TRUE.equals(classSchedule.getNeedsNewCoach());
        if (!waitingForCoach && classSchedule.getAvailableSlots() > 0) {
            throw new ConflictException("This class has open spots — register directly instead of waitlisting.");
        }
        if (classRegistrationRepository.findLiveByClassScheduleIdAndClientId(classScheduleId, clientProfileId)
                .filter(r -> r.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.REGISTERED
                        || r.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED
                        || r.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.NO_SHOW)
                .isPresent()) {
            throw new ConflictException("You already have a place in this class.");
        }
        ClientProfile client = findClient(clientProfileId);
        // A waitlist place turns into a booking; not while the client owes money.
        clientDebtGuard.requireNoDebt(clientProfileId);
        if (repo.findByClientIdAndClassScheduleIdAndStatusIn(clientProfileId, classScheduleId, ACTIVE_STATUSES).isPresent()) {
            throw new ConflictException("You're already on the waitlist for this class.");
        }
        return toResponse(repo.save(WaitlistEntry.builder()
                .client(client).targetType(WaitlistTargetType.GYM_CLASS)
                .classSchedule(classSchedule).status(WaitlistStatus.WAITING).build()));
    }

    @Transactional
    void leave(Long entryId, Long clientProfileId) {
        WaitlistEntry entry = findOwnedEntry(entryId, clientProfileId);
        if (entry.getStatus() != WaitlistStatus.WAITING) {
            throw new ConflictException("Only a waiting entry can be left — an active offer must be confirmed or left to expire.");
        }
        entry.setStatus(WaitlistStatus.CANCELLED);
        repo.save(entry);
    }

    @Transactional(readOnly = true)
    List<WaitlistEntryResponse> listForClient(Long clientProfileId) {
        return repo.findByClientId(clientProfileId).stream().map(this::toResponse).toList();
    }

    // ── offering (triggered by a cancellation elsewhere in the app) ─────────

    // Runs inside the AFTER_COMMIT synchronization of the transaction that
    // cancelled the booking/registration — the original transaction's
    // resources are still bound to the thread at this point, so a plain
    // @Transactional write here can silently join that stale context instead
    // of really committing. offerWriter forces a REQUIRES_NEW transaction
    // through its own bean proxy (self-invocation would skip the proxy).
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSlotFreed(SlotFreedEvent event) {
        offerWriter.offerToAll(repo.findByAvailabilitySlotIdAndStatus(event.availabilitySlotId(), WaitlistStatus.WAITING));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onClassSpotFreed(ClassSpotFreedEvent event) {
        // No offer a client could not take: a class waiting for a new coach
        // refuses the registration an offer turns into, so its waitlist is
        // held until the gym assigns one (ClassScheduleServiceImpl.assignCoach
        // offers then).
        boolean waitingForCoach = classScheduleRepository.findById(event.classScheduleId())
                .map(s -> Boolean.TRUE.equals(s.getNeedsNewCoach())).orElse(false);
        if (waitingForCoach) return;
        offerWriter.offerToAll(repo.findByClassScheduleIdAndStatus(event.classScheduleId(), WaitlistStatus.WAITING));
    }

    // ── confirming (first to accept wins) ────────────────────────────────

    @Transactional
    Object confirmSlotOffer(Long entryId, Long clientProfileId, ConfirmSlotOfferRequest body) {
        WaitlistEntry entry = requireLiveOffer(entryId, clientProfileId, WaitlistTargetType.COACH_SLOT);
        try {
            Object booking = bookingService.createBooking(new CreateBookingRequest(
                    clientProfileId, entry.getAvailabilitySlot().getId(), body.sessionType(), body.price(),
                    body.clientPackageId(), body.clientMembershipId(), body.promoCode(), body.useCredit(),
                    false, body.paymentMethod()));
            entry.setStatus(WaitlistStatus.CONFIRMED);
            repo.save(entry);
            expireSiblingOffers(entry);
            return booking;
        } catch (RuntimeException ex) {
            entry.setStatus(WaitlistStatus.EXPIRED);
            repo.save(entry);
            throw new ConflictException("Someone else already claimed this spot.");
        }
    }

    @Transactional
    void confirmClassOffer(Long entryId, Long clientProfileId, String promoCode,
                           String paymentMethod, Long clientMembershipId) {
        WaitlistEntry entry = requireLiveOffer(entryId, clientProfileId, WaitlistTargetType.GYM_CLASS);
        try {
            classRegistrationService.register(entry.getClassSchedule().getId(), clientProfileId,
                    promoCode, paymentMethod, clientMembershipId);
            entry.setStatus(WaitlistStatus.CONFIRMED);
            repo.save(entry);
            expireSiblingOffers(entry);
        } catch (RuntimeException ex) {
            entry.setStatus(WaitlistStatus.EXPIRED);
            repo.save(entry);
            throw new ConflictException("Someone else already claimed this spot.");
        }
    }

    private void expireSiblingOffers(WaitlistEntry winner) {
        List<WaitlistEntry> siblings = winner.getTargetType() == WaitlistTargetType.COACH_SLOT
                ? repo.findByAvailabilitySlotIdAndStatus(winner.getAvailabilitySlot().getId(), WaitlistStatus.OFFERED)
                : repo.findByClassScheduleIdAndStatus(winner.getClassSchedule().getId(), WaitlistStatus.OFFERED);
        siblings.forEach(s -> s.setStatus(WaitlistStatus.EXPIRED));
        repo.saveAll(siblings);
    }

    private WaitlistEntry requireLiveOffer(Long entryId, Long clientProfileId, WaitlistTargetType expectedType) {
        WaitlistEntry entry = findOwnedEntry(entryId, clientProfileId);
        if (entry.getTargetType() != expectedType) {
            throw new ConflictException("This offer isn't for a " + expectedType.name().toLowerCase().replace('_', ' ') + ".");
        }
        if (entry.getStatus() != WaitlistStatus.OFFERED) {
            throw new ConflictException("This offer is no longer active.");
        }
        if (entry.getOfferExpiresAt() == null || entry.getOfferExpiresAt().isBefore(LocalDateTime.now())) {
            entry.setStatus(WaitlistStatus.EXPIRED);
            repo.save(entry);
            throw new ConflictException("This offer has expired.");
        }
        return entry;
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private WaitlistEntry findOwnedEntry(Long entryId, Long clientProfileId) {
        WaitlistEntry entry = repo.findById(entryId)
                .orElseThrow(() -> new ResourceNotFoundException("Waitlist entry not found: " + entryId));
        if (!entry.getClient().getId().equals(clientProfileId)) {
            throw new ConflictException("This waitlist entry doesn't belong to this client.");
        }
        return entry;
    }

    private ClientProfile findClient(Long clientProfileId) {
        return clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));
    }

    WaitlistEntryResponse toResponse(WaitlistEntry e) {
        AvailabilitySlot slot = e.getAvailabilitySlot();
        ClassSchedule cls = e.getClassSchedule();
        return new WaitlistEntryResponse(
                e.getId(), e.getTargetType().name(), e.getStatus().name(), e.getOfferExpiresAt(),
                slot != null ? slot.getCoach().getId() : null,
                slot != null ? slot.getCoach().getUser().getFullName() : null,
                slot != null ? slot.getSlotDate() : null,
                slot != null ? slot.getStartTime() : null,
                slot != null ? slot.getEndTime() : null,
                cls != null ? cls.getId() : null,
                cls != null ? cls.getClassName() : null,
                cls != null ? cls.getGym().getBusinessName() : null,
                cls != null ? cls.getClassDate() : null,
                cls != null ? cls.getStartTime() : null
        );
    }
}

record WaitlistEntryResponse(
        Long id, String targetType, String status, LocalDateTime offerExpiresAt,
        Long coachProfileId, String coachName,
        java.time.LocalDate slotDate, java.time.LocalTime startTime, java.time.LocalTime endTime,
        Long classScheduleId, String className, String gymName,
        java.time.LocalDate classDate, java.time.LocalTime classStartTime
) {}

record ConfirmSlotOfferRequest(
        String sessionType, BigDecimal price, Long clientPackageId,
        Long clientMembershipId, String promoCode, Boolean useCredit,
        String paymentMethod
) {}

record ConfirmClassOfferRequest(String promoCode, String paymentMethod,
                                /** Claim the spot with a class-including membership
                                 *  instead of paying for it. */
                                Long clientMembershipId) {}

@RestController
@RequestMapping("/api/waitlist")
@RequiredArgsConstructor
class WaitlistController {

    private final WaitlistServiceImpl service;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    // Same shape as class registration: the path names the slot or class, which
    // has to stay open to a client with no relationship to it yet, so the
    // caller-supplied clientProfileId was the only say in whose name the entry
    // went under. Joining costs nothing, but an entry can turn into an offer,
    // and confirming an offer does charge — so it is pinned to the session too.
    @PostMapping("/slots/{slotId}")
    public ResponseEntity<WaitlistEntryResponse> joinSlotWaitlist(
            @PathVariable Long slotId, @RequestParam(required = false) Long clientProfileId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.joinSlotWaitlist(slotId, sessionOwnership.requireOwnClientProfile(clientProfileId)));
    }

    @PostMapping("/classes/{classScheduleId}")
    public ResponseEntity<WaitlistEntryResponse> joinClassWaitlist(
            @PathVariable Long classScheduleId, @RequestParam(required = false) Long clientProfileId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.joinClassWaitlist(classScheduleId, sessionOwnership.requireOwnClientProfile(clientProfileId)));
    }

    // findOwnedEntry checks the entry against the clientProfileId it is handed,
    // but both halves came from the caller — that is self-consistency, not
    // authorization. A victim's entryId paired with the victim's own
    // clientProfileId satisfied it exactly, so these three are pinned to the
    // session like the joins above. The parameter stays accepted so the
    // existing client keeps working; it is a claim now, not an instruction.
    @DeleteMapping("/{entryId}")
    public ResponseEntity<Void> leave(@PathVariable Long entryId,
                                      @RequestParam(required = false) Long clientProfileId) {
        service.leave(entryId, sessionOwnership.requireOwnClientProfile(clientProfileId));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/clients/{clientProfileId}")
    public ResponseEntity<List<WaitlistEntryResponse>> listForClient(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(service.listForClient(clientProfileId));
    }

    // The expensive one: this reaches createBooking with a payment method, so
    // an unpinned id created a real charged booking in someone else's name.
    @PostMapping("/{entryId}/confirm-slot")
    public ResponseEntity<Object> confirmSlotOffer(
            @PathVariable Long entryId, @RequestParam(required = false) Long clientProfileId,
            @Valid @RequestBody ConfirmSlotOfferRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.confirmSlotOffer(
                entryId, sessionOwnership.requireOwnClientProfile(clientProfileId), request));
    }

    @PostMapping("/{entryId}/confirm-class")
    public ResponseEntity<Void> confirmClassOffer(
            @PathVariable Long entryId, @RequestParam(required = false) Long clientProfileId,
            @Valid @RequestBody ConfirmClassOfferRequest request) {
        service.confirmClassOffer(entryId, sessionOwnership.requireOwnClientProfile(clientProfileId),
                request.promoCode(), request.paymentMethod(), request.clientMembershipId());
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }
}
