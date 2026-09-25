package com.example.fitlink.booking.service;

import com.example.fitlink.common.util.ApprovalGate;
import com.example.fitlink.common.util.CancellationWindow;

import com.example.fitlink.booking.dto.BookingDtos.*;
import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingLifecycleStatus;
import com.example.fitlink.booking.model.BookingPaymentMethod;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.model.SessionNote;
import com.example.fitlink.booking.model.SessionType;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.booking.repository.SessionNoteRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.notification.CreditNotifier;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.loyalty.service.LoyaltyPointsService;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.penalty.service.PenaltyService;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.pkg.service.PackageCancellationService;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.sessiontype.service.SessionPricingResolver;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    /** US-58b — strikes at which a coach is auto-flagged for admin review. */
    static final int STRIKE_THRESHOLD = 3;

    private final BookingRepository           bookingRepository;
    private final com.example.fitlink.payment.service.EarningsCreditService earningsCreditService;
    private final AvailabilitySlotRepository  availabilitySlotRepository;
    private final ClientProfileRepository     clientProfileRepository;
    private final SessionNoteRepository       sessionNoteRepository;
    private final CoachProfileRepository      coachProfileRepository;
    private final ClientMembershipRepository  clientMembershipRepository;
    private final PenaltyService              penaltyService;
    private final ClientPackageService        clientPackageService;
    private final PackageCancellationService  packageCancellationService;
    private final PromoRedemptionService      promoRedemptionService;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final SessionPricingResolver      sessionPricing;
    private final LoyaltyPointsService        loyaltyPointsService;
    private final CreditNotifier              creditNotifier;
    private final com.example.fitlink.common.notification.NotificationService notificationService;
    private final SlotCapacityService         slotCapacityService;
    private final com.example.fitlink.payment.service.PaymentService paymentService;
    private final com.example.fitlink.qr.service.QrCredentialService qrCredentialService;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;
    private final com.example.fitlink.penalty.service.ClientDebtGuard clientDebtGuard;
    private final com.example.fitlink.schedule.service.LateCancellationFees lateCancellationFees;
    private final com.example.fitlink.auth.web.ClientContact clientContact;
    private final com.example.fitlink.booking.repository.BookingStatusChangeRepository statusChangeRepository;

    @Override
    @Transactional
    public BookingResponse createBooking(CreateBookingRequest request) {
        // Locked, not merely loaded. A credit-paid booking checks the balance
        // and then spends it, and two bookings of two DIFFERENT slots take two
        // different slot locks — so the slot lock below does nothing to stop
        // the same 100 EGP being spent twice. See
        // ClientProfileRepository.findByIdForUpdate, and ClientMembershipService
        // which locks for exactly this reason.
        //
        // LOCK ORDER: client -> slot, and nothing may reverse it. Reschedule
        // locks a slot and never a client, so the order is consistent today;
        // keep it that way or the two paths deadlock against each other.
        ClientProfile client = clientProfileRepository.findByIdForUpdate(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client not found: " + request.clientProfileId()));

        // US-22b — no new bookings while the client owes money (ClientDebtGuard).
        clientDebtGuard.requireNoDebt(client.getId());

        // Locked, not merely loaded: the capacity check below counts seats and
        // then takes one, and two clients counting the same free seat both get
        // it. See AvailabilitySlotRepository.findByIdForUpdate — the lock has
        // to be held from before the count until the booking is committed.
        AvailabilitySlot slot = availabilitySlotRepository.findByIdForUpdate(request.availabilitySlotId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Slot not found: " + request.availabilitySlotId()));

        ApprovalGate.requireSellable(slot.getCoach());
        // In person, not while the coach's gym is suspended (owner decision
        // 2026-09-19) — unless drawn from a package already held, which carries on.
        com.example.fitlink.common.util.SuspensionGate.requireSellable(slot, request.clientPackageId() != null);
        Long coachId  = slot.getCoach().getId();
        Long clientId = client.getId();

        // A slot seats maxClients people, so "taken" is a seat count, not a flag.
        if (slotCapacityService.isFull(slot)) {
            throw new ConflictException(slotCapacityService.capacityOf(slot) > 1
                    ? "This session is full."
                    : "This slot is already booked.");
        }
        if (bookingRepository.existsLiveBySlotIdAndClientId(slot.getId(), clientId)) {
            throw new ConflictException("You're already booked into this session.");
        }

        // ── Rule 0: minimum booking notice period (US-44) ─────────────────────
        Integer minNoticeHours = slot.getCoach().getMinNoticeHours();
        if (minNoticeHours != null) {
            LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
            if (slotStart.isBefore(LocalDateTime.now().plusHours(minNoticeHours))) {
                throw new ConflictException(
                        "This coach requires at least " + minNoticeHours + " hour"
                        + (minNoticeHours == 1 ? "" : "s") + " of advance notice for bookings.");
            }
        }

        // ── Rule 1: one session per day per coach ─────────────────────────────
        // Prepaid access is exempt: a client on a package or membership has
        // already paid for the entitlement, and capping it at one session a day
        // would make it unusable for anyone training twice in a day.
        boolean prepaid = request.clientPackageId() != null || request.clientMembershipId() != null;
        LocalDateTime dayStart = slot.getSlotDate().atStartOfDay();
        LocalDateTime dayEnd   = dayStart.plusDays(1);
        if (!prepaid && bookingRepository.existsByClientIdAndCoachIdBetween(
                clientId, coachId, dayStart, dayEnd)) {
            throw new ConflictException(
                    "You already have a booking with this coach on " + slot.getSlotDate()
                    + ". Only one session per day is allowed.");
        }

        // ── Rule 1b: can't overlap a class the client is already registered for ──
        if (classRegistrationRepository.existsOverlappingForClient(
                clientId, slot.getSlotDate(), slot.getStartTime(), slot.getEndTime())) {
            throw new ConflictException(
                    "You already have a class registered at this time. Please choose a different slot.");
        }

        // ── Rule 2: assessment only for first-time clients ────────────────────
        SessionType sessionType = SessionType.valueOf(request.sessionType());
        if ((sessionType == SessionType.ASSESSMENT_IN_PERSON
                || sessionType == SessionType.ASSESSMENT_ONLINE)
                && bookingRepository.hasCompletedSessionWithCoach(clientId, coachId)) {
            throw new ConflictException(
                    "Assessment sessions are only available for clients who have not yet "
                    + "completed a session with this coach.");
        }

        // US-16a — booking-time only validates/reserves package credit; the
        // actual decrement happens when the booking's code is scanned
        // (QrSettlementService.settleSession) — not here, and not at completion.
        ClientPackage clientPackage = null;
        if (request.clientPackageId() != null) {
            clientPackage = clientPackageService.requireValidCredit(
                    request.clientPackageId(), clientId, isOnline(sessionType), coachId);
        }

        // ── The price is the server's to decide, not the caller's ────────────
        // request.price() used to be trusted verbatim. It became booking.price,
        // which is what the coach and the gym are paid on and what is taken out
        // of My Credit below — so a client posting {"price": 1} bought a 500 EGP
        // session for 1, and a negative price paid them. Every sibling purchase
        // path already reads the price off the server-side entity: a package
        // from coachPackage.getPrice(), a membership from tier.getPrice(), a
        // class from classSchedule.getPriceEgp(). This was the one that did not.
        //
        // Resolved from the SLOT's delivery mode rather than the requested
        // session type, so the two can't disagree. The same resolver backs the
        // price the client was shown (AvailabilityServiceImpl) and the gap
        // charged on a reschedule, so all three agree by construction.
        BigDecimal serverPrice = BigDecimal.ZERO;
        if (!prepaid) {
            serverPrice = sessionPricing.resolve(
                    slot.getCoach(), sessionPricing.sessionTypeIdFor(slot.getDeliveryMode()));
            if (serverPrice == null) {
                // Unreachable for a properly published slot — slot creation
                // refuses a mode the coach hasn't priced — but a booking that
                // can't be priced must fail loudly rather than become free.
                throw new ConflictException(
                        "This coach hasn't set a price for this session type yet.");
            }
            // request.price() is now only an estimate to check against, never
            // the figure charged. A mismatch means the client was shown one
            // price and the coach changed it before they confirmed; say so
            // instead of silently charging either number. This is also what
            // catches the frontend's `price: price ?? 0` when its own lookup
            // failed, which used to book the session free.
            if (request.price() != null && request.price().compareTo(serverPrice) != 0) {
                throw new ConflictException(
                        "The price of this session has changed. Please refresh and try again.");
            }
        }

        boolean useCredit = Boolean.TRUE.equals(request.useCredit());
        if (useCredit) {
            if (clientPackage != null) {
                throw new ConflictException("Cannot pay with My Credit and a package at the same time.");
            }
            if (client.getCreditBalance().compareTo(serverPrice) < 0) {
                throw new ConflictException("Insufficient credit.");
            }
        }

        // A gym membership covers unlimited free in-person sessions —
        // mutually exclusive with every other payment method.
        ClientMembership clientMembership = null;
        if (request.clientMembershipId() != null) {
            if (clientPackage != null || useCredit) {
                throw new ConflictException("Cannot combine a membership with a package or credit payment.");
            }
            clientMembership = clientMembershipRepository.findById(request.clientMembershipId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Membership not found: " + request.clientMembershipId()));
            if (!clientMembership.getClient().getId().equals(clientId)) {
                throw new ConflictException("This membership doesn't belong to this client.");
            }
            if (clientMembership.getExpiresAt().isBefore(LocalDateTime.now())) {
                throw new ConflictException("This membership has expired.");
            }
            if (clientMembership.getPaymentConfirmationStatus() != PaymentConfirmationStatus.CONFIRMED) {
                throw new ConflictException(
                        clientMembership.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING
                        ? "This membership isn't active yet — your cash payment still needs to be confirmed."
                        : "This membership was cancelled because the payment wasn't confirmed.");
            }
            CoachProfile coach = slot.getCoach();
            if (coach.getAffiliatedGym() == null
                    || !coach.getAffiliatedGym().getId().equals(clientMembership.getGym().getId())) {
                throw new ConflictException("This membership isn't valid with this coach.");
            }
            // A coach-specific tier fixes who trains you for the life of the
            // membership; a general tier covers any coach at the gym.
            CoachProfile tierCoach = clientMembership.getMembershipTier().getCoachProfile();
            if (tierCoach != null && !tierCoach.getId().equals(coach.getId())) {
                throw new ConflictException("This membership is only valid for sessions with "
                        + tierCoach.getUser().getFullName() + ".");
            }
            if (isOnline(sessionType)) {
                throw new ConflictException("Memberships only cover in-person sessions.");
            }
        }

        // ── git Booking entity uses field name "slot", not "availabilitySlot" ──
        BookingPaymentMethod method =
                resolvePaymentMethod(request, clientPackage, clientMembership, useCredit);

        // A slot's delivery mode decides what can be booked into it. An
        // in-person slot is a room and a time; it can't host an online session,
        // and an online slot has no room to turn up to.
        boolean slotIsOnline = slot.getDeliveryMode() == DeliveryMode.ONLINE;
        boolean typeIsOnline = request.sessionType() != null
                && request.sessionType().contains("ONLINE");
        if (slotIsOnline != typeIsOnline) {
            throw new ConflictException(slotIsOnline
                    ? "This is an online slot — pick an online session type."
                    : "This is an in-person slot — pick an in-person session type.");
        }

        // Cash can't be handed over through a screen. An online session has no
        // desk to pay at, so it must be settled up front — card, credit, or a
        // package/membership the client already bought.
        if (method == BookingPaymentMethod.CASH
                && slot.getDeliveryMode() == DeliveryMode.ONLINE) {
            throw new ConflictException(
                    "Online sessions can't be paid in cash. Pay by card, credit, or use a package.");
        }

        Booking booking = bookingRepository.save(Booking.builder()
                .client(client)
                .coach(slot.getCoach())
                .availabilitySlot(slot)      // entity field is named availabilitySlot (from entity-fix.zip)
                .sessionType(sessionType)
                .status(BookingStatus.CONFIRMED)
                .scheduledStart(LocalDateTime.of(slot.getSlotDate(), slot.getStartTime()))
                .scheduledEnd(LocalDateTime.of(slot.getSlotDate(), slot.getEndTime()))
                // Prepaid at purchase time, so the booking itself costs nothing.
                .price(clientMembership != null || clientPackage != null
                        ? BigDecimal.ZERO : serverPrice)
                .clientPackage(clientPackage)
                .clientMembership(clientMembership)
                .coachAssignmentPending(Boolean.TRUE.equals(request.randomCoach()))
                .paymentMethod(method)
                // Cash hasn't actually arrived yet — it counts once the coach
                // (or the gym, for an affiliated coach) says they were paid.
                .paymentConfirmationStatus(method == BookingPaymentMethod.CASH
                        ? PaymentConfirmationStatus.PENDING
                        : PaymentConfirmationStatus.CONFIRMED)
                .build());

        // The booking row has to exist before the seat count can see it.
        bookingRepository.flush();
        slotCapacityService.refreshFullFlag(slot);

        if (useCredit) {
            client.setCreditBalance(client.getCreditBalance().subtract(serverPrice));
            clientProfileRepository.save(client);
            creditNotifier.debited(client.getUser().getId(), serverPrice,
                    "a session with " + slot.getCoach().getUser().getFullName());
        } else if (request.promoCode() != null && !request.promoCode().isBlank()
                && clientPackage == null && clientMembership == null) {
            // US-17 — package/credit/membership-covered bookings don't take a
            // promo (no money changes hands at booking time for those, the
            // discount would have nowhere to apply).
            BigDecimal discounted = promoRedemptionService.redeem(request.promoCode(), client.getId(),
                    PromoContextType.BOOKING, booking.getId(), coachId, null, serverPrice);
            booking.setPrice(discounted);
            booking = bookingRepository.save(booking);
        }

        // Card and credit are collected now but not EARNED now — the session
        // hasn't happened. Recorded HELD, which parks the money in the
        // platform's account until the session's QR is scanned. Cash isn't
        // collected at all yet; its payment is written by the scan instead.
        // Recorded last, after any promo discount, so the payment matches what
        // the client was actually charged.
        boolean cash = booking.getPaymentMethod() == BookingPaymentMethod.CASH;
        if (booking.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED) {
            paymentService.recordSessionPayment(booking, com.example.fitlink.payment.model.SettlementStatus.HELD);
        }

        // Every booking gets a credential, including one funded by a package or
        // membership that settles no money — attendance and loyalty points hang
        // off the scan too, and those apply however the session was paid for.
        qrCredentialService.issueForBooking(booking,
                cash ? com.example.fitlink.qr.model.QrSettlementMode.CONFIRM_CASH : com.example.fitlink.qr.model.QrSettlementMode.RELEASE_HELD);

        // The coach has just had a slot taken and, until now, was told nothing —
        // their schedule simply changed under them. Skipped when the gym still
        // has to assign someone: there is no coach yet to tell.
        if (!Boolean.TRUE.equals(booking.getCoachAssignmentPending())) {
            notificationService.notify(slot.getCoach().getUser().getId(),
                    "New booking",
                    client.getUser().getFullName() + " booked you for "
                            + booking.getScheduledStart().toLocalDate() + " at "
                            + booking.getScheduledStart().toLocalTime() + ".",
                "booking.created", java.util.Map.of("client", String.valueOf(client.getUser().getFullName()), "date", String.valueOf(booking.getScheduledStart().toLocalDate()), "time", String.valueOf(booking.getScheduledStart().toLocalTime())));
        }

        return toResponse(booking);
    }

    @Override
    @Transactional
    public BookingResponse attachCalendarEvent(Long bookingId, AttachCalendarEventRequest request) {
        Booking booking = findBooking(bookingId);
        booking.setGoogleCalendarEventId(request.googleCalendarEventId());
        return toResponse(bookingRepository.save(booking));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> listForClient(Long clientProfileId,
            org.springframework.data.domain.Pageable pageable) {
        // Live and completed only — a cancelled or no-show booking is the
        // admin's to see (owner decision 2026-09-23).
        return toResponses(bookingRepository.findVisibleByClientId(clientProfileId, pageable));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> listForCoach(Long coachProfileId,
            org.springframework.data.domain.Pageable pageable) {
        return toResponses(bookingRepository.findVisibleByCoachId(coachProfileId, pageable));
    }

    @Override
    @Transactional(readOnly = true)
    public BookingResponse getById(Long bookingId) {
        return toResponse(findBooking(bookingId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> listPendingAssignmentsForGym(Long gymId) {
        return toResponses(bookingRepository.findPendingAssignmentByGymId(gymId));
    }

    @Override
    @Transactional
    public BookingResponse confirmAssignment(Long bookingId) {
        Booking booking = findBooking(bookingId);
        booking.setCoachAssignmentPending(false);
        return toResponse(bookingRepository.save(booking));
    }

    @Override
    @Transactional
    public BookingResponse reassignCoach(Long bookingId, Long newCoachProfileId) {
        Booking booking = findBooking(bookingId);
        if (!Boolean.TRUE.equals(booking.getCoachAssignmentPending())) {
            throw new ConflictException("This booking isn't awaiting coach assignment.");
        }
        CoachProfile newCoach = coachProfileRepository.findById(newCoachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + newCoachProfileId));
        ApprovalGate.requireSellable(newCoach);

        AvailabilitySlot oldSlot = booking.getAvailabilitySlot();
        AvailabilitySlot newSlot = availabilitySlotRepository.findOpenSlotForReassignment(
                newCoachProfileId, oldSlot.getSlotDate(), oldSlot.getStartTime(), oldSlot.getEndTime())
                .orElseThrow(() -> new ConflictException(
                        "This coach doesn't have an open slot at this time."));
        // A session drawn from a package the client already holds is not a
        // sale, so it moves into an in-person slot even while the gym is
        // suspended — the paid package gets finished (owner decision
        // 2026-09-20). Anything else stays refused.
        com.example.fitlink.common.util.SuspensionGate.requireSellable(newSlot, booking.getClientPackage() != null);

        try {
            booking.setCoach(newCoach);
            booking.setAvailabilitySlot(newSlot);
            booking.setCoachAssignmentPending(false);
            // saveAndFlush (not save) — forces the unique-constraint check to
            // happen here, inside the try, instead of silently at commit time.
            BookingResponse response = toResponse(bookingRepository.saveAndFlush(booking));
            slotCapacityService.refreshFullFlag(newSlot);
            slotCapacityService.refreshFullFlag(oldSlot);
            return response;
        } catch (DataIntegrityViolationException e) {
            // uq_bookings_slot_client — this client already holds a live
            // booking on the new coach's slot at this time.
            throw new ConflictException("This coach's slot at this time can't be used — pick another.");
        }
    }

    @Override
    @Transactional
    public BookingResponse cancelBooking(Long bookingId) {
        Booking booking = findBookingForUpdate(bookingId);
        if (booking.isExternal()) {
            // No client to cancel as, and none of the client's refund rules
            // apply: the coach's cancel is the only way out of one.
            throw new ConflictException("This is an external booking — its coach cancels it.");
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED)
            throw new ConflictException("Only confirmed bookings can be cancelled.");
        if (booking.getScheduledStart().isBefore(LocalDateTime.now()))
            throw new ConflictException("Cannot cancel a booking that has already started.");
        // US-16b — package-paid bookings go through the coach's return/consume
        // decision instead of Phase 3's automatic penalty charge.
        if (booking.getClientPackage() != null) {
            // A live booking never took its session — only completion takes one
            // (phase_bs) — so this normally returns nothing; it is the guard that
            // the coach's late-cancel CONSUME starts from an intact package.
            clientPackageService.returnSessionIfTaken(booking);
            packageCancellationService.createPendingDecisionIfApplicable(booking);
        } else {
            // Paid up front (card or credit): the refund is the payment itself —
            // all of it, or half inside two hours, with the kept half left held
            // for admin to send to the coach (owner decision 2026-09-18). Before
            // this, nothing came back and a late cancel added a 50% fee on top.
            // Nothing paid yet (cash): the client owes the late fee, as before.
            BigDecimal refunded = paymentService.refundClientCancellation(booking);
            if (refunded.signum() > 0) {
                creditNotifier.credited(booking.getClient().getUser().getId(), refunded,
                        "you cancelled your session");
                if (CancellationWindow.isWithinPenaltyWindow(booking.getScheduledStart())) {
                    notificationService.notify(booking.getCoach().getUser().getId(), "Late cancellation",
                            "A client cancelled a session with you within 2 hours of the start time. "
                                    + "EGP " + refunded + " of the price was kept as a late-cancellation fee "
                                    + "and will be sent to you by FitLink.",
                            "penalty.lateCancellationHeldCoach", java.util.Map.of("amount", String.valueOf(refunded)));
                }
            } else {
                penaltyService.chargeForLateBookingCancellation(booking);
            }
        }
        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(LocalDateTime.now());
        booking.setCancelledBy("CLIENT");
        bookingRepository.save(booking);
        // A promo use comes back on the same 2-hour boundary as the refund
        // (owner decision 2026-09-18): early, yes; late, it stays spent.
        promoRedemptionService.clientCancelled(PromoContextType.BOOKING, bookingId, booking.getScheduledStart());
        Long freedSlotId = booking.getAvailabilitySlot().getId();
        availabilitySlotRepository.unBookByBookingId(bookingId);
        // US-43b — let anyone waiting for this exact slot know it's open again.
        eventPublisher.publishEvent(new com.example.fitlink.booking.event.SlotFreedEvent(freedSlotId));

        // The counterpart to the booking notification: a coach who was told a
        // slot was taken has to be told when it is given back, or they keep
        // planning around a session that is no longer happening.
        notificationService.notify(booking.getCoach().getUser().getId(),
                "Booking cancelled",
                booking.getClient().getUser().getFullName() + " cancelled their session on "
                        + booking.getScheduledStart().toLocalDate() + ".",
                "booking.cancelledByClient", java.util.Map.of("client", String.valueOf(booking.getClient().getUser().getFullName()), "date", String.valueOf(booking.getScheduledStart().toLocalDate())));

        return toResponse(booking);
    }

    /** US-58a/US-58b — unlike a client cancelling (which only penalizes the
     *  client if it's late), the coach backing out of a commitment always
     *  refunds the client in full and always costs the coach a flat fee,
     *  regardless of notice given. Also records a strike toward US-58b's
     *  admin review flag. */
    @Override
    @Transactional
    public BookingResponse coachCancelBooking(Long bookingId, Long coachProfileId) {
        Booking booking = findBookingForUpdate(bookingId);
        if (!booking.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This booking doesn't belong to this coach.");
        }
        if (booking.isExternal()) return cancelExternalBooking(booking);
        if (booking.getStatus() != BookingStatus.CONFIRMED)
            throw new ConflictException("Only confirmed bookings can be cancelled.");
        if (booking.getScheduledStart().isBefore(LocalDateTime.now()))
            throw new ConflictException("Cannot cancel a booking that has already started.");

        // A group session the coach calls off — this is the last booking still
        // on it — gives a late canceller's kept half back to them; one of
        // several does not (owner rule 2026-09-19). Before this booking is
        // cancelled, because it is one of the people the rule counts.
        lateCancellationFees.onCoachCancellation(booking);
        refundForCoachCancellation(booking);

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(LocalDateTime.now());
        booking.setCancelledBy("COACH");
        bookingRepository.save(booking);
        // Not the client's doing, so any promo use comes back, however late.
        promoRedemptionService.providerCancelled(PromoContextType.BOOKING, bookingId);
        Long freedSlotId = booking.getAvailabilitySlot().getId();
        availabilitySlotRepository.unBookByBookingId(bookingId);
        eventPublisher.publishEvent(new com.example.fitlink.booking.event.SlotFreedEvent(freedSlotId));

        penaltyService.chargeCoachForCancellation(booking);
        recordCancellationStrike(booking.getCoach());

        return toResponse(booking);
    }

    // ── External bookings (phase_bq) ─────────────────────────────────────────

    /**
     * Books someone the coach arranged directly, outside FitLink, into one of
     * the coach's own slots. It is a seat and nothing more: no FitLink client,
     * no payment (NOT_APPLICABLE), no QR code, no package, membership, credit,
     * promo or points, no notification. It takes the seat the same way a
     * FitLink booking does — under the slot's lock, counted by
     * SlotCapacityService — so the two can never together overfill a slot.
     *
     * <p>None of the FitLink client rules apply either (notice period, one a
     * day, assessments, debt): those protect the client and the marketplace,
     * and this client is neither's.
     */
    @Override
    @Transactional
    public BookingResponse createExternalBooking(Long coachProfileId, CreateExternalBookingRequest request) {
        // The same lock a FitLink booking takes before it counts seats; held
        // until commit, so of two requests for the last seat one waits and
        // then finds the slot full.
        AvailabilitySlot slot = availabilitySlotRepository.findByIdForUpdate(request.availabilitySlotId())
                .filter(s -> s.getCoach().getId().equals(coachProfileId))
                .orElseThrow(() -> new ResourceNotFoundException("Slot not found: " + request.availabilitySlotId()));
        LocalDateTime start = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
        LocalDateTime end = LocalDateTime.of(slot.getSlotDate(), slot.getEndTime());
        if (!end.isAfter(LocalDateTime.now())) {
            throw new ConflictException("This session has already ended.");
        }
        if (slotCapacityService.isFull(slot)) {
            throw new ConflictException(slotCapacityService.capacityOf(slot) > 1
                    ? "This session is full."
                    : "This slot is already booked.");
        }

        Booking booking = bookingRepository.save(Booking.builder()
                .bookingSource(com.example.fitlink.booking.model.BookingSource.EXTERNAL)
                .externalClientName(request.clientName().strip())
                .externalClientPhone(request.clientPhone().strip())
                .coach(slot.getCoach())
                .availabilitySlot(slot)
                .sessionType(slot.getDeliveryMode() == DeliveryMode.ONLINE ? SessionType.ONLINE : SessionType.INDIVIDUAL)
                .status(BookingStatus.CONFIRMED)
                .scheduledStart(start)
                .scheduledEnd(end)
                // Whatever the client paid, they paid the coach; FitLink charged nothing.
                .price(BigDecimal.ZERO)
                .paymentConfirmationStatus(PaymentConfirmationStatus.NOT_APPLICABLE)
                .build());
        bookingRepository.flush();
        slotCapacityService.refreshFullFlag(slot);
        return toResponse(booking);
    }

    @Override
    @Transactional
    public BookingResponse updateExternalBooking(Long bookingId, Long coachProfileId,
                                                 UpdateExternalBookingRequest request) {
        Booking booking = requireOwnExternal(bookingId, coachProfileId);
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new ConflictException("This booking was cancelled.");
        }
        booking.setExternalClientName(request.clientName().strip());
        booking.setExternalClientPhone(request.clientPhone().strip());
        return toResponse(bookingRepository.save(booking));
    }

    /**
     * The coach cancelling an external booking: whenever they like — before
     * the session, inside the two-hour window, after it started — because none
     * of FitLink's cancellation rules are about this client. The seat comes
     * back and that is all: no refund, fee, strike, promo, package or message.
     * A second press answers with the cancelled booking and changes nothing.
     */
    private BookingResponse cancelExternalBooking(Booking booking) {
        if (booking.getStatus() == BookingStatus.CANCELLED) return toResponse(booking);
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new ConflictException("Only a live booking can be cancelled.");
        }
        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(LocalDateTime.now());
        booking.setCancelledBy("COACH");
        bookingRepository.saveAndFlush(booking);
        AvailabilitySlot slot = booking.getAvailabilitySlot();
        slotCapacityService.refreshFullFlag(slot);
        // A seat on a session still to come is worth offering to the waitlist.
        if (booking.getScheduledStart().isAfter(LocalDateTime.now())) {
            eventPublisher.publishEvent(new com.example.fitlink.booking.event.SlotFreedEvent(slot.getId()));
        }
        return toResponse(booking);
    }

    /** Locked, external, and this coach's — 404 otherwise, as OwnershipGuard answers. */
    private Booking requireOwnExternal(Long bookingId, Long coachProfileId) {
        return bookingRepository.findByIdForUpdate(bookingId)
                .filter(Booking::isExternal)
                .filter(b -> b.getCoach().getId().equals(coachProfileId))
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
    }

    private void recordCancellationStrike(CoachProfile coach) {
        coach.setCancellationStrikes(coach.getCancellationStrikes() + 1);
        if (coach.getCancellationStrikes() >= STRIKE_THRESHOLD) {
            coach.setFlaggedForReview(true);
        }
        coachProfileRepository.save(coach);
    }

    @Override
    @Transactional
    public BookingResponse completeBookingAsCoach(Long bookingId, Long coachProfileId) {
        // Locked: a second tap of "Mark as completed" waits for the first and
        // then finds it COMPLETED, instead of both passing the check below.
        Booking booking = findBookingForUpdate(bookingId);
        if (!booking.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This booking doesn't belong to this coach.");
        }
        BookingLifecycleStatus lifecycle = BookingLifecycleStatus.of(booking);
        // Never an external booking (owner, 2026-09-24): completion is what
        // clears a session's money for admin to send, and FitLink holds none
        // for this one. It stays live until the coach cancels it.
        if (booking.isExternal()) {
            throw new ConflictException("External bookings aren't marked as completed.");
        }
        // Already done — by this coach a moment ago, or a retried request.
        // Answer with the booking as it is rather than an error, and run none
        // of the completion side effects a second time.
        if (lifecycle == BookingLifecycleStatus.COMPLETED) return toResponse(booking);
        // ATTENDED -> COMPLETED is the only way a coach completes a session
        // (owner decision 2026-09-23). The scan is the proof the client came;
        // the end time passing proves nothing.
        if (lifecycle != BookingLifecycleStatus.ATTENDED) {
            throw new ConflictException(switch (lifecycle) {
                case UPCOMING, ACTIVE -> "The client's QR code hasn't been scanned yet. Scan it to check them in, "
                        + "then mark the session completed.";
                case CANCELLED -> "This booking was cancelled.";
                case NO_SHOW -> "This booking was marked as a no-show.";
                default -> "This booking can't be marked as completed.";
            });
        }
        // Self-invocation, so the @Transactional on completeBooking is ignored —
        // deliberately harmless here, because this method's own annotation is
        // applied through the proxy and the delegate runs inside that same
        // transaction. Splitting it across beans would buy nothing.
        return completeBooking(bookingId, "COACH");
    }

    @Override
    @Transactional
    public BookingResponse completeBooking(Long bookingId, String completedBy) {
        Booking booking = findBookingForUpdate(bookingId);
        if (booking.isExternal())
            throw new ConflictException("External bookings aren't marked as completed.");
        if (booking.getStatus() != BookingStatus.CONFIRMED)
            throw new ConflictException("Only confirmed bookings can be marked as completed.");
        booking.setStatus(BookingStatus.COMPLETED);
        booking.setCompletedBy(completedBy);
        booking.setCompletedAt(LocalDateTime.now());
        Booking saved = bookingRepository.save(booking);

        // Completing a scanned session is what takes a session-count package's
        // session (phase_bs, owner brief 2026-09-25: scan + completion, never
        // the scan alone, never the booking). Once per booking, whoever calls.
        // Before the missing-plan check below, which hands it back.
        clientPackageService.takeSessionForCompletedBooking(saved);

        // A plan-less online session hands its session back, but only one the
        // scan actually took — see chargeCoachForMissingOnlinePlan. Once per
        // booking: one an admin reopened already paid it the first time.
        if (!statusChangeRepository.wasReopened(bookingId)) {
            penaltyService.chargeCoachForMissingOnlinePlan(saved);
        }

        // US-48 — completing a session earns the client loyalty points, but only
        // if it was actually paid for. A session whose cash never arrived is
        // penalised, not rewarded; a still-pending one hasn't been settled yet,
        // and the auto-confirm sweep will award it once the window closes.
        if (booking.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED) {
            // Completing no longer pays out here — the session's QR scan does.
        }

        return toResponse(saved);
    }

    /**
     * What the client gets back when the coach cancels on them, by how they paid:
     *
     *  - PACKAGE / MEMBERSHIP — nothing to return in money. The reserved session
     *    frees itself the moment this booking stops counting as CONFIRMED, so
     *    the package credit comes back on its own (see requireValidCredit). A
     *    code scanned early already took its session; that one is handed back.
     *  - VISA / CREDIT — money actually left the client, so it goes to My Credit.
     *  - CASH — never collected, so there is nothing to hand back.
     *
     * A booking taken before paymentMethod was recorded falls back to refunding,
     * which is what used to happen unconditionally.
     */
    private void refundForCoachCancellation(Booking booking) {
        if (booking.getClientPackage() != null) {
            clientPackageService.returnSessionIfTaken(booking);
            return;
        }
        if (booking.getClientMembership() != null) return;

        BookingPaymentMethod method = booking.getPaymentMethod();
        boolean refunds = method == null || method.refundsToCredit();
        if (!refunds) return;

        // What was actually paid comes back, by reversing the payment. This
        // used to credit the list price, so a promo-discounted booking refunded
        // more than the client paid (re-verification 2026-09-18).
        BigDecimal amount = paymentService.refundPortionOfSessionPayment(booking, BigDecimal.valueOf(100));
        if (amount.signum() <= 0) return;

        ClientProfile client = booking.getClient();
        // §0.2a 2 — moved in the database, not read-modify-write.
        earningsCreditService.moveClient(client, amount);
        creditNotifier.credited(client.getUser().getId(), amount,
                "your cancelled session was refunded");
    }

    /** How the booking was funded. The package/membership/credit paths are
     *  authoritative — the request's VISA/CASH only applies when none of them
     *  covered it. Defaults to VISA so an older client that omits it behaves
     *  as before (refund on cancellation). */
    private BookingPaymentMethod resolvePaymentMethod(
            CreateBookingRequest request, ClientPackage clientPackage,
            ClientMembership clientMembership, boolean useCredit) {
        if (clientPackage != null)    return BookingPaymentMethod.PACKAGE;
        if (clientMembership != null) return BookingPaymentMethod.MEMBERSHIP;
        if (useCredit)                return BookingPaymentMethod.CREDIT;
        return "CASH".equalsIgnoreCase(request.paymentMethod())
                ? BookingPaymentMethod.CASH : BookingPaymentMethod.VISA;
    }

    private boolean isOnline(SessionType sessionType) {
        return sessionType.isOnline();
    }

    @Override
    @Transactional
    public SessionNoteResponse saveSessionNote(Long bookingId, Long coachProfileId, SaveSessionNoteRequest request) {
        Booking booking = findBooking(bookingId);
        if (!booking.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This booking does not belong to that coach.");
        }
        if (booking.isExternal()) {
            // A note sits on the FitLink client's record; there is none.
            throw new ConflictException("Notes are kept for FitLink clients only.");
        }
        if (booking.getStatus() != BookingStatus.COMPLETED) {
            throw new ConflictException("Notes can only be added to completed sessions.");
        }
        if (LocalDateTime.now().isAfter(booking.getScheduledEnd().plusDays(1))) {
            throw new ConflictException("Notes can only be added or edited within a day of the session.");
        }

        SessionNote note = sessionNoteRepository.findByBookingId(bookingId).orElseGet(() -> {
            CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                    .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
            return SessionNote.builder()
                    .booking(booking)
                    .coach(coach)
                    .client(booking.getClient())
                    .build();
        });
        note.setNoteText(request.noteText());
        return toNoteResponse(sessionNoteRepository.save(note));
    }

    @Override
    @Transactional(readOnly = true)
    public SessionNoteResponse getSessionNote(Long bookingId, Long coachProfileId) {
        SessionNote note = sessionNoteRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("No note for booking: " + bookingId));
        if (!note.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This note does not belong to that coach.");
        }
        return toNoteResponse(note);
    }

    private Booking findBooking(Long bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
    }

    /** For every status change — see BookingRepository.findByIdForUpdate. */
    private Booking findBookingForUpdate(Long bookingId) {
        return bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
    }

    private BookingResponse toResponse(Booking booking) {
        return toResponse(booking, booking.isExternal() ? java.util.Set.of()
                : clientContact.reachable(java.util.List.of(booking.getClient().getId())));
    }

    /** A page of bookings, asking once — not once per row — whose profile the
     *  caller may open. */
    private List<BookingResponse> toResponses(List<Booking> bookings) {
        java.util.Set<Long> reachable = clientContact.reachable(
                bookings.stream().filter(b -> !b.isExternal()).map(b -> b.getClient().getId()).toList());
        return bookings.stream().map(b -> toResponse(b, reachable)).toList();
    }

    private BookingResponse toResponse(Booking booking, java.util.Set<Long> reachableClients) {
        return new BookingResponse(
                booking.getId(),
                booking.isExternal() ? null : booking.getClient().getId(),
                booking.holderName(),
                booking.getCoach().getId(),
                booking.getSessionType().name(),
                booking.getStatus().name(),
                booking.getScheduledStart(),
                booking.getScheduledEnd(),
                booking.getPrice(),
                booking.getGoogleCalendarEventId(),
                booking.getCompletedBy(),
                booking.getClientPackage() != null ? booking.getClientPackage().getId() : null,
                booking.getCoachAssignmentPending(),
                booking.getClientMembership() != null ? booking.getClientMembership().getId() : null,
                booking.getAvailabilitySlot() != null ? booking.getAvailabilitySlot().getId() : null,
                booking.getPaymentConfirmationStatus() != null
                        ? booking.getPaymentConfirmationStatus().name() : null,
                booking.getAvailabilitySlot() != null
                        ? booking.getAvailabilitySlot().getDeliveryMode().name() : null,
                booking.getCoach().getAffiliatedGym() != null
                        ? booking.getCoach().getAffiliatedGym().getId() : null,
                booking.getCoach().getAffiliatedGym() != null
                        ? booking.getCoach().getAffiliatedGym().getBusinessName() : null,
                clientContact.phoneOnBooking(booking),
                !booking.isExternal() && reachableClients.contains(booking.getClient().getId()),
                booking.getCoach().getUser().getFullName(),
                BookingLifecycleStatus.of(booking).name(),
                booking.getAttendedAt(),
                booking.getCompletedAt(),
                booking.getBookingSource().name(),
                booking.getBookingSource().clientType()
        );
    }

    private SessionNoteResponse toNoteResponse(SessionNote note) {
        return new SessionNoteResponse(
                note.getId(),
                note.getBooking().getId(),
                note.getNoteText(),
                note.getCreatedAt(),
                note.getUpdatedAt()
        );
    }
}
