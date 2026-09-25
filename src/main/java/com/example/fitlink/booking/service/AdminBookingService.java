package com.example.fitlink.booking.service;

import com.example.fitlink.booking.dto.AdminBookingDtos.*;
import com.example.fitlink.booking.event.SlotFreedEvent;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingLifecycleStatus;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.model.BookingStatusChange;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.booking.repository.BookingStatusChangeRepository;
import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.CreditNotifier;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.example.fitlink.booking.model.BookingLifecycleStatus.*;

/**
 * Admin → Bookings (owner decision 2026-09-23): every booking with its whole
 * lifecycle, and the admin's hand on it.
 *
 * <h2>What an admin can do</h2>
 * <ul>
 *   <li><b>Cancel</b> an UPCOMING, ACTIVE or ATTENDED booking. The seat is
 *       freed and both sides are told. <b>No money moves</b> and nobody is
 *       charged or struck — the admin refunds by hand if the client is owed.</li>
 *   <li><b>No-show</b> an UPCOMING or ACTIVE booking. The client gets one
 *       no-show strike. A package booking whose code was never scanned takes the
 *       session it reserved. Held card/credit money stays held and is never
 *       sendable to the coach; the admin refunds by hand if they choose.</li>
 *   <li><b>Refund</b> a booking the admin cancelled or no-showed — once. The
 *       payment is reversed into My Credit the way every session refund is
 *       (PaymentService.refundPortionOfSessionPayment), a package session the
 *       booking took comes back, and a promo use is returned.</li>
 *   <li><b>Correct</b> anything (owner, 2026-09-24): any status can be set
 *       from any other, for when a bug left one wrong. Leaving CANCELLED takes
 *       the seat back if it is still free; leaving NO_SHOW takes the strike
 *       and any forfeited package session back. A correction changes the
 *       record, not the ledger: it takes no package session, awards no points,
 *       is not payout evidence, does not run completion's charges, and does
 *       not reverse a refund or fee an earlier cancellation already made.</li>
 * </ul>
 *
 * <h2>Exactly once</h2>
 * Every change holds the booking's row lock (the one the coach's completion
 * and a QR scan take), and asking for the status a booking already has
 * changes nothing and answers 200 — so a double tap is one change, one strike,
 * one history row. A refund is refused once {@code admin_refunded_at} is set.
 */
@Service
@RequiredArgsConstructor
public class AdminBookingService {

    static final int MAX_PAGE_SIZE = 100;
    private static final BigDecimal FULL_REFUND = new BigDecimal("100");
    private static final String ADMIN = "ADMIN";

    private final BookingRepository bookingRepository;
    private final BookingStatusChangeRepository statusChangeRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final ClientPackageRepository clientPackageRepository;
    private final ClientPackageService clientPackageService;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final EarningsCreditService earningsCreditService;
    private final PromoRedemptionService promoRedemptionService;
    private final QrCredentialRepository credentialRepository;
    private final SlotCapacityService slotCapacityService;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final CreditNotifier creditNotifier;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLog auditLog;

    // ── reading ──────────────────────────────────────────────────────────────

    /**
     * Newest start first. {@code status} is a lifecycle status or null for all;
     * {@code from}/{@code to} bound the session date, both inclusive;
     * {@code q} matches the booking id, or the client's, coach's or gym's name.
     */
    @Transactional(readOnly = true)
    public AdminBookingPage list(String status, LocalDate from, LocalDate to, String q,
                                 Integer page, Integer size) {
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size <= 0 ? 25 : Math.min(size, MAX_PAGE_SIZE);
        BookingLifecycleStatus lifecycle = parseStatusOrNull(status);
        LocalDateTime now = LocalDateTime.now();

        var result = bookingRepository.findAll(spec(lifecycle, from, to, q, now),
                PageRequest.of(p, s, Sort.by(Sort.Order.desc("scheduledStart"), Sort.Order.desc("id"))));
        List<AdminBookingRow> rows = result.getContent().stream().map(b -> row(b, now)).toList();
        // How many of each status the date and search filters match, so every
        // filter chip says what is behind it — an empty No-show reads as 0.
        java.util.Map<String, Long> counts = new java.util.LinkedHashMap<>();
        for (BookingLifecycleStatus each : BookingLifecycleStatus.values()) {
            counts.put(each.name(), bookingRepository.count(spec(each, from, to, q, now)));
        }
        return new AdminBookingPage(rows, p, s, result.hasNext(), result.getTotalElements(), counts);
    }

    @Transactional(readOnly = true)
    public AdminBookingDetail detail(Long bookingId) {
        return detailOf(find(bookingId));
    }

    // ── changing ─────────────────────────────────────────────────────────────

    @Transactional
    public AdminBookingDetail setStatus(Long bookingId, String requested, String reason, Long adminUserId) {
        BookingLifecycleStatus target = parseStatusOrNull(requested);
        if (target == null) throw new ConflictException("Unknown booking status: " + requested);
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        LocalDateTime now = LocalDateTime.now();
        BookingLifecycleStatus current = BookingLifecycleStatus.of(booking, now);

        // UPCOMING and ACTIVE are one stored state — live, not checked in —
        // and the start time decides which one shows. Either button asks for
        // that state; what the booking then reads as is the clock's answer.
        boolean liveTarget = target == UPCOMING || target == ACTIVE;
        if (liveTarget) target = now.isBefore(booking.getScheduledStart()) ? UPCOMING : ACTIVE;

        // Already there: a second tap, or a retry. Nothing changes, nothing is
        // struck twice, no second history row. Any other status can be set
        // from any state, at any time (owner, 2026-09-24).
        if (current == target) return detailOf(booking);
        requireSettableForExternal(booking.isExternal(), target);

        // Leave the current terminal state first, undoing what entering it did.
        if (current == CANCELLED || current == NO_SHOW) restore(booking, current, target);

        switch (target) {
            case CANCELLED -> cancel(booking, now);
            case NO_SHOW -> noShow(booking, now);
            case COMPLETED -> {
                booking.setStatus(BookingStatus.COMPLETED);
                booking.setCompletedAt(now);
                booking.setCompletedBy(ADMIN);
                // Completed + scanned is what takes a package session (phase_bs),
                // whoever completes it; once per booking, so re-completing after a
                // reopen takes nothing more.
                if (!booking.isExternal()) clientPackageService.takeSessionForCompletedBooking(booking);
            }
            case ATTENDED -> {
                booking.setStatus(BookingStatus.CONFIRMED);
                if (booking.getAttendedAt() == null) booking.setAttendedAt(now);
                booking.setCompletedAt(null);
                booking.setCompletedBy(null);
                // Reopened: the session completion took goes back, and the live
                // booking reserves it again.
                if (current == COMPLETED) clientPackageService.returnSessionIfTaken(booking);
            }
            case UPCOMING, ACTIVE -> {
                booking.setStatus(BookingStatus.CONFIRMED);
                booking.setAttendedAt(null);
                booking.setCompletedAt(null);
                booking.setCompletedBy(null);
                if (current == COMPLETED) clientPackageService.returnSessionIfTaken(booking);
            }
        }
        bookingRepository.saveAndFlush(booking);
        if (target == CANCELLED || current == CANCELLED) {
            slotCapacityService.refreshFullFlag(booking.getAvailabilitySlot());
        }
        record(booking, current.name(), target.name(), adminUserId, reason);
        return detailOf(booking);
    }

    /**
     * The admin's manual refund of a booking they cancelled or no-showed.
     * Refused when already refunded, and when there is nothing to give back.
     */
    @Transactional
    public AdminBookingDetail refund(Long bookingId, String reason, Long adminUserId) {
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        if (!closedByAdmin(booking)) {
            throw new ConflictException("Only a booking an admin cancelled or marked as a no-show is refunded here.");
        }
        if (booking.getAdminRefundedAt() != null) {
            throw new ConflictException("This booking has already been refunded.");
        }
        if (booking.isExternal()) {
            throw new ConflictException("An external booking was never paid through FitLink, so there is nothing to refund.");
        }
        if (!refundable(booking)) {
            throw new ConflictException("Nothing was paid for this booking that FitLink can return.");
        }

        // Card, credit, or cash already confirmed: whatever the payment still
        // carries comes back — out of escrow while held, off the coach's and
        // gym's credit once sent (reverseSplit).
        BigDecimal money = paymentService.refundPortionOfSessionPayment(booking, FULL_REFUND);
        if (money.signum() > 0) {
            earningsCreditService.moveClient(booking.getClient(), money);
            creditNotifier.credited(booking.getClient().getUser().getId(), money,
                    "an admin refunded your session");
        }
        // A package session the booking took — forfeited by the no-show, or
        // taken by a scan before the admin cancelled — goes back.
        boolean sessionBack = false;
        if (Boolean.TRUE.equals(booking.getPackageSessionForfeited())) {
            ClientPackage pkg = booking.getClientPackage();
            pkg.returnOneSession();
            clientPackageRepository.save(pkg);
            booking.setPackageSessionForfeited(false);
            sessionBack = true;
        } else if (booking.getClientPackage() != null) {
            sessionBack = clientPackageService.returnSessionIfTaken(booking);
        }
        promoRedemptionService.providerCancelled(PromoContextType.BOOKING, booking.getId());

        booking.setAdminRefundedAt(LocalDateTime.now());
        booking.setAdminRefundAmount(money);
        bookingRepository.save(booking);

        if (sessionBack) {
            notificationService.notify(booking.getClient().getUser().getId(), "Session returned",
                    "The package session for your booking on " + booking.getScheduledStart().toLocalDate()
                            + " was returned to your package.",
                    "booking.adminPackageSessionReturned",
                    Map.of("date", String.valueOf(booking.getScheduledStart().toLocalDate())));
        }
        String status = BookingLifecycleStatus.of(booking).name();
        statusChangeRepository.save(BookingStatusChange.builder()
                .booking(booking).fromStatus(status).toStatus("REFUNDED")
                .actor(userRepository.getReferenceById(adminUserId))
                .reason(reason(reason, "EGP " + money + (sessionBack ? " + 1 package session" : "")))
                .build());
        auditLog.record("booking.adminRefund", "bookingId", booking.getId(), "amount", money,
                "packageSessionReturned", sessionBack, "adminUserId", adminUserId);
        return detailOf(booking);
    }

    // ── the transitions ──────────────────────────────────────────────────────

    private void cancel(Booking booking, LocalDateTime now) {
        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(now);
        booking.setCancelledBy(ADMIN);
        // A seat on a session still to come is worth offering to the waitlist.
        if (booking.getScheduledStart().isAfter(now)) {
            eventPublisher.publishEvent(new SlotFreedEvent(booking.getAvailabilitySlot().getId()));
        }
        String date = String.valueOf(booking.getScheduledStart().toLocalDate());
        // An external client has no FitLink account to tell; the coach is told.
        if (booking.isExternal()) {
            notificationService.notify(booking.getCoach().getUser().getId(), "Booking cancelled",
                    "FitLink cancelled " + booking.holderName() + "'s session on " + date + ".",
                    "booking.cancelledByAdminCoach",
                    Map.of("client", String.valueOf(booking.holderName()), "date", date));
            return;
        }
        notificationService.notify(booking.getClient().getUser().getId(), "Booking cancelled",
                "FitLink cancelled your session with " + booking.getCoach().getUser().getFullName()
                        + " on " + date + ".",
                "booking.cancelledByAdminClient",
                Map.of("coach", String.valueOf(booking.getCoach().getUser().getFullName()), "date", date));
        notificationService.notify(booking.getCoach().getUser().getId(), "Booking cancelled",
                "FitLink cancelled " + booking.getClient().getUser().getFullName() + "'s session on " + date + ".",
                "booking.cancelledByAdminCoach",
                Map.of("client", String.valueOf(booking.getClient().getUser().getFullName()), "date", date));
    }

    private void noShow(Booking booking, LocalDateTime now) {
        booking.setStatus(BookingStatus.NO_SHOW);
        booking.setNoShowAt(now);
        // A record and nothing more: no FitLink client to strike or tell, no
        // package to forfeit.
        if (booking.isExternal()) return;

        // A package booking that has not taken its session has been holding one
        // (countConfirmedByClientPackageId), which would come back by itself the
        // moment the booking stops being CONFIRMED. A no-show forfeits it
        // instead (the existing no-show rule, kept by the 2026-09-25 brief);
        // only the admin's refund returns it. One that already took its session
        // (a completed booking an admin now calls a no-show) takes no second.
        ClientPackage pkg = booking.getClientPackage();
        if (pkg != null && pkg.getSessionsRemaining() != null
                && booking.getPackageSessionUsedAt() == null
                && !Boolean.TRUE.equals(booking.getPackageSessionForfeited())) {
            clientPackageService.consumeSessionIfApplicable(pkg.getId());
            booking.setPackageSessionForfeited(true);
        }

        ClientProfile client = clientProfileRepository.findByIdForUpdate(booking.getClient().getId()).orElseThrow();
        client.setNoShowStrikes(client.getNoShowStrikes() + 1);
        clientProfileRepository.save(client);

        String date = String.valueOf(booking.getScheduledStart().toLocalDate());
        notificationService.notify(client.getUser().getId(), "Marked as a no-show",
                "Your session with " + booking.getCoach().getUser().getFullName() + " on " + date
                        + " was marked as a no-show.",
                "booking.noShowClient",
                Map.of("coach", String.valueOf(booking.getCoach().getUser().getFullName()), "date", date));
    }

    /**
     * Takes a booking out of CANCELLED or NO_SHOW, undoing what entering it did:
     * the seat is taken back (if still free), the no-show strike and a
     * forfeited package session are given back.
     *
     * <p>Money is not touched either way. A client's or coach's own
     * cancellation already refunded and charged by its rules, and an admin
     * refund already went to My Credit; reopening the booking reverses none of
     * that. A later refund can only return what the payment still carries, so
     * nothing is refunded twice.
     */
    private void restore(Booking booking, BookingLifecycleStatus from, BookingLifecycleStatus to) {
        if (from == CANCELLED) {
            // The seat was given back, and may have been taken since.
            if (!booking.isExternal() && bookingRepository.existsLiveBySlotIdAndClientId(
                    booking.getAvailabilitySlot().getId(), booking.getClient().getId())) {
                throw new ConflictException("The client already holds another booking in this slot.");
            }
            if (slotCapacityService.isFull(booking.getAvailabilitySlot())) {
                throw new ConflictException("This session's seat has been taken since it was cancelled.");
            }
            // A package booking that took no session, going live, starts reserving one again.
            if (to.isLive() && booking.getClientPackage() != null
                    && booking.getPackageSessionUsedAt() == null) {
                ClientPackage pkg = booking.getClientPackage();
                if (pkg.getSessionsRemaining() != null
                        && pkg.getSessionsRemaining() - clientPackageService.reservedSessions(pkg.getId()) <= 0) {
                    throw new ConflictException("The client's package has no session left to hold for this booking.");
                }
            }
            booking.setCancelledAt(null);
            booking.setCancelledBy(null);
        } else if (!booking.isExternal()) {
            ClientProfile client = clientProfileRepository.findByIdForUpdate(booking.getClient().getId()).orElseThrow();
            client.setNoShowStrikes(Math.max(0, client.getNoShowStrikes() - 1));
            clientProfileRepository.save(client);
            if (Boolean.TRUE.equals(booking.getPackageSessionForfeited())) {
                ClientPackage pkg = booking.getClientPackage();
                pkg.returnOneSession();
                clientPackageRepository.save(pkg);
                booking.setPackageSessionForfeited(false);
            }
            booking.setNoShowAt(null);
        } else {
            booking.setNoShowAt(null);
        }
    }

    /** What an admin may set this booking to: anything, any time (owner,
     *  2026-09-24). UPCOMING and ACTIVE both mean "live, not checked in"; the
     *  start time decides which the booking then shows. */
    static List<BookingLifecycleStatus> allowedTransitions(Booking booking, BookingLifecycleStatus current,
                                                           LocalDateTime now) {
        return booking.isExternal() ? EXTERNAL_TARGETS
                : List.of(UPCOMING, ACTIVE, ATTENDED, COMPLETED, CANCELLED, NO_SHOW);
    }

    /** An external booking or place is never ATTENDED (it has no QR) nor
     *  COMPLETED (owner, 2026-09-24: completion clears money for admin to
     *  send, and FitLink holds none for it). */
    public static final List<BookingLifecycleStatus> EXTERNAL_TARGETS =
            List.of(UPCOMING, ACTIVE, CANCELLED, NO_SHOW);

    public static void requireSettableForExternal(boolean external, BookingLifecycleStatus target) {
        if (external && !EXTERNAL_TARGETS.contains(target)) {
            throw new ConflictException("An external booking can't be marked as "
                    + target.name().toLowerCase(Locale.ROOT) + ".");
        }
    }

    // ── reading helpers ──────────────────────────────────────────────────────

    private static boolean closedByAdmin(Booking b) {
        return b.getStatus() == BookingStatus.NO_SHOW
                || (b.getStatus() == BookingStatus.CANCELLED && ADMIN.equals(b.getCancelledBy()));
    }

    /** Something FitLink could give back: payment money it still carries, or a
     *  package session this booking took. */
    private boolean refundable(Booking b) {
        if (Boolean.TRUE.equals(b.getPackageSessionForfeited())) return true;
        if (b.getClientPackage() != null && b.getClientPackage().getSessionsRemaining() != null
                && b.getPackageSessionUsedAt() != null) return true;
        return paymentRepository.findByBookingId(b.getId()).map(AdminBookingService::carried)
                .orElse(BigDecimal.ZERO).signum() > 0;
    }

    private static BigDecimal carried(Payment p) {
        if (p.getStatus() != PaymentStatus.COMPLETED) return BigDecimal.ZERO;
        return nz(p.getCoachPayoutAmount()).add(nz(p.getGymPayoutAmount()));
    }

    private AdminBookingRow row(Booking b, LocalDateTime now) {
        BookingLifecycleStatus lifecycle = BookingLifecycleStatus.of(b, now);
        var gym = b.getCoach().getAffiliatedGym();
        boolean canRefund = !b.isExternal() && closedByAdmin(b) && b.getAdminRefundedAt() == null && refundable(b);
        return new AdminBookingRow(
                b.getId(),
                b.isExternal() ? null : b.getClient().getId(), b.holderName(),
                b.getCoach().getId(), b.getCoach().getUser().getFullName(),
                gym != null ? gym.getId() : null, gym != null ? gym.getBusinessName() : null,
                b.isExternal() ? "EXTERNAL"
                        : b.getClientPackage() != null ? "PACKAGE" : b.getClientMembership() != null ? "MEMBERSHIP" : "SESSION",
                b.getSessionType().name(),
                b.getAvailabilitySlot() != null ? b.getAvailabilitySlot().getDeliveryMode().name() : null,
                b.getScheduledStart(), b.getScheduledEnd(),
                lifecycle.name(),
                b.getPrice(),
                b.getPaymentMethod() != null ? b.getPaymentMethod().name() : null,
                b.getPaymentConfirmationStatus() != null ? b.getPaymentConfirmationStatus().name() : null,
                b.getAttendedAt(), b.getCompletedAt(), b.getCompletedBy(),
                b.getCancelledAt(), b.getCancelledBy(), b.getNoShowAt(),
                b.getAdminRefundedAt(), b.getAdminRefundAmount(),
                allowedTransitions(b, lifecycle, now).stream().map(Enum::name).toList(),
                canRefund,
                b.getBookingSource().name(),
                b.getBookingSource().clientType(),
                b.isExternal() ? b.getExternalClientPhone() : null);
    }

    private AdminBookingDetail detailOf(Booking b) {
        Payment payment = paymentRepository.findByBookingId(b.getId()).orElse(null);
        List<QrCredential> scans = credentialRepository.findUsedByBookingId(b.getId());
        QrCredential scan = scans.isEmpty() ? null : scans.get(0);
        List<StatusChangeRow> history = statusChangeRepository.findByBookingId(b.getId()).stream()
                .map(c -> new StatusChangeRow(c.getFromStatus(), c.getToStatus(),
                        c.getActor() != null ? c.getActor().getFullName() : null,
                        c.getReason(), c.getChangedAt()))
                .toList();
        return new AdminBookingDetail(
                row(b, LocalDateTime.now()),
                b.getClientPackage() != null ? b.getClientPackage().getId() : null,
                b.getClientMembership() != null ? b.getClientMembership().getId() : null,
                payment != null ? payment.getId() : null,
                payment != null ? payment.getAmount() : null,
                payment != null ? payment.getStatus().name() : null,
                payment != null && payment.getSettlementStatus() != null ? payment.getSettlementStatus().name() : null,
                payment != null ? carried(payment) : BigDecimal.ZERO,
                scan != null ? scan.getUsedAt() : null,
                scan != null && scan.getUsedBy() != null ? scan.getUsedBy().getFullName() : null,
                b.isExternal() || b.getClient().getNoShowStrikes() == null ? 0 : b.getClient().getNoShowStrikes(),
                b.getCoach().getCancellationStrikes() == null ? 0 : b.getCoach().getCancellationStrikes(),
                history);
    }

    private void record(Booking booking, String from, String to, Long adminUserId, String reason) {
        statusChangeRepository.save(BookingStatusChange.builder()
                .booking(booking).fromStatus(from).toStatus(to)
                .actor(userRepository.getReferenceById(adminUserId))
                .reason(reason(reason, null))
                .build());
        auditLog.record("booking.adminStatus", "bookingId", booking.getId(), "from", from, "to", to,
                "adminUserId", adminUserId);
    }

    private static String reason(String given, String fallback) {
        String r = given == null || given.isBlank() ? fallback : given.strip();
        return r == null ? null : r.length() > 500 ? r.substring(0, 500) : r;
    }

    private Booking find(Long bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
    }

    private static BookingLifecycleStatus parseStatusOrNull(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) return null;
        try {
            return BookingLifecycleStatus.valueOf(status.strip().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            throw new ConflictException("Unknown booking status: " + status);
        }
    }

    /** The lifecycle filter in SQL — the same rules as BookingLifecycleStatus.of. */
    private static Specification<Booking> spec(BookingLifecycleStatus lifecycle, LocalDate from, LocalDate to,
                                               String q, LocalDateTime now) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (lifecycle != null) {
                var status = root.get("status");
                var attended = root.get("attendedAt");
                var start = root.<LocalDateTime>get("scheduledStart");
                switch (lifecycle) {
                    case UPCOMING -> where.add(cb.and(cb.equal(status, BookingStatus.CONFIRMED),
                            cb.isNull(attended), cb.greaterThan(start, now)));
                    case ACTIVE -> where.add(cb.and(cb.equal(status, BookingStatus.CONFIRMED),
                            cb.isNull(attended), cb.lessThanOrEqualTo(start, now)));
                    case ATTENDED -> where.add(cb.and(cb.equal(status, BookingStatus.CONFIRMED),
                            cb.isNotNull(attended)));
                    case COMPLETED -> where.add(cb.equal(status, BookingStatus.COMPLETED));
                    case CANCELLED -> where.add(cb.equal(status, BookingStatus.CANCELLED));
                    case NO_SHOW -> where.add(cb.equal(status, BookingStatus.NO_SHOW));
                }
            }
            if (from != null) {
                where.add(cb.greaterThanOrEqualTo(root.get("scheduledStart"), from.atStartOfDay()));
            }
            if (to != null) {
                where.add(cb.lessThan(root.get("scheduledStart"), to.plusDays(1).atStartOfDay()));
            }
            if (q != null && !q.isBlank()) {
                String term = q.strip();
                // LEFT: an external booking has no client account (phase_bq),
                // and is found by the name and phone the coach typed instead.
                var client = root.join("client", JoinType.LEFT).join("user", JoinType.LEFT);
                var coachJoin = root.join("coach");
                var coach = coachJoin.join("user");
                var gym = coachJoin.join("affiliatedGym", JoinType.LEFT);
                String like = "%" + term.toLowerCase(Locale.ROOT) + "%";
                List<Predicate> any = new ArrayList<>(List.of(
                        cb.like(cb.lower(client.get("fullName")), like),
                        cb.like(cb.lower(root.get("externalClientName")), like),
                        cb.like(root.get("externalClientPhone"), "%" + term + "%"),
                        cb.like(cb.lower(coach.get("fullName")), like),
                        cb.like(cb.lower(gym.get("businessName")), like)));
                String digits = term.startsWith("#") ? term.substring(1) : term;
                if (digits.matches("\\d{1,18}")) any.add(cb.equal(root.get("id"), Long.valueOf(digits)));
                where.add(cb.or(any.toArray(Predicate[]::new)));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
