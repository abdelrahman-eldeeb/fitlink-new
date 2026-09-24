package com.example.fitlink.schedule.service;

import com.example.fitlink.booking.dto.AdminBookingDtos.*;
import com.example.fitlink.booking.model.BookingLifecycleStatus;
import com.example.fitlink.booking.model.BookingStatusChange;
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
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.schedule.event.ClassSpotFreedEvent;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.example.fitlink.booking.model.BookingLifecycleStatus.*;

/**
 * Admin → Bookings → Classes: every class place with the same lifecycle,
 * actions and rules as a session (AdminBookingService; owner, 2026-09-24:
 * "the exact same rules").
 *
 * <ul>
 *   <li><b>Cancel</b>: the place is given back to the class; client and gym
 *       are told. No money moves, no fee, no strike.</li>
 *   <li><b>No-show</b>: one client no-show strike (the counter sessions use).
 *       The place stays taken. No money moves.</li>
 *   <li><b>Refund</b>, once, of a place an admin cancelled or no-showed: the
 *       class payment reversed into My Credit, a promo use returned.</li>
 *   <li><b>Any status from any status</b>, for a bug. Leaving CANCELLED takes
 *       a place again if the class has one free; leaving NO_SHOW takes the
 *       strike back. A correction changes the record only — never money,
 *       points or payout evidence.</li>
 * </ul>
 * Every change holds the place's row lock; asking for the status it already
 * has changes nothing.
 */
@Service
@RequiredArgsConstructor
public class AdminClassRegistrationService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final BigDecimal FULL_REFUND = new BigDecimal("100");
    private static final String ADMIN = "ADMIN";

    private final ClassRegistrationRepository registrationRepository;
    private final ClassScheduleRepository scheduleRepository;
    private final BookingStatusChangeRepository statusChangeRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final EarningsCreditService earningsCreditService;
    private final PromoRedemptionService promoRedemptionService;
    private final QrCredentialRepository credentialRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final CreditNotifier creditNotifier;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLog auditLog;

    @Transactional(readOnly = true)
    public AdminBookingPage list(String status, LocalDate from, LocalDate to, String q, Integer page, Integer size) {
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size <= 0 ? 25 : Math.min(size, MAX_PAGE_SIZE);
        BookingLifecycleStatus lifecycle = parse(status);
        LocalDateTime now = LocalDateTime.now();
        var result = registrationRepository.findAll(spec(lifecycle, from, to, q, now),
                PageRequest.of(p, s, Sort.by(Sort.Order.desc("classSchedule.classDate"),
                        Sort.Order.desc("classSchedule.startTime"), Sort.Order.desc("id"))));
        List<AdminBookingRow> rows = result.getContent().stream().map(r -> row(r, now)).toList();
        Map<String, Long> counts = new LinkedHashMap<>();
        for (BookingLifecycleStatus each : BookingLifecycleStatus.values()) {
            counts.put(each.name(), registrationRepository.count(spec(each, from, to, q, now)));
        }
        return new AdminBookingPage(rows, p, s, result.hasNext(), result.getTotalElements(), counts);
    }

    @Transactional(readOnly = true)
    public AdminBookingDetail detail(Long registrationId) {
        return detailOf(registrationRepository.findById(registrationId)
                .filter(r -> r.getStatus() != RegistrationStatus.FULL)
                .orElseThrow(() -> new ResourceNotFoundException("Class registration not found: " + registrationId)));
    }

    @Transactional
    public AdminBookingDetail setStatus(Long registrationId, String requested, String reason, Long adminUserId) {
        BookingLifecycleStatus target = parse(requested);
        if (target == null) throw new ConflictException("Unknown status: " + requested);
        ClassRegistration reg = lock(registrationId);
        LocalDateTime now = LocalDateTime.now();
        BookingLifecycleStatus current = BookingLifecycleStatus.of(reg, now);
        ClassSchedule schedule = reg.getClassSchedule();

        // UPCOMING and ACTIVE are one state; the class start decides which shows.
        if (target == UPCOMING || target == ACTIVE) {
            target = now.isBefore(start(schedule)) ? UPCOMING : ACTIVE;
        }
        if (current == target) return detailOf(reg);
        com.example.fitlink.booking.service.AdminBookingService.requireSettableForExternal(reg.isExternal(), target);

        if (current == CANCELLED) {
            // The place went back to the class; take one again if there is one.
            ClassSchedule locked = scheduleRepository.findByIdForUpdate(schedule.getId()).orElseThrow();
            if (!reg.isExternal()) {
                registrationRepository.findLiveByClassScheduleIdAndClientId(schedule.getId(), reg.getClient().getId())
                        .filter(other -> !other.getId().equals(reg.getId()))
                        .ifPresent(other -> { throw new ConflictException(
                                "The client already holds another place in this class."); });
            }
            if (locked.getAvailableSlots() <= 0) {
                throw new ConflictException("This class has no free place left to give back to this client.");
            }
            locked.setAvailableSlots(locked.getAvailableSlots() - 1);
            scheduleRepository.save(locked);
            reg.setCancelledAt(null);
            reg.setCancelledBy(null);
        } else if (current == NO_SHOW) {
            if (!reg.isExternal()) {
                ClientProfile client = clientProfileRepository.findByIdForUpdate(reg.getClient().getId()).orElseThrow();
                client.setNoShowStrikes(Math.max(0, client.getNoShowStrikes() - 1));
                clientProfileRepository.save(client);
            }
            reg.setNoShowAt(null);
        }

        switch (target) {
            case CANCELLED -> cancel(reg, now);
            case NO_SHOW -> noShow(reg, now);
            case COMPLETED -> {
                reg.setStatus(RegistrationStatus.COMPLETED);
                reg.setCompletedAt(now);
                reg.setCompletedBy(ADMIN);
            }
            case ATTENDED -> {
                reg.setStatus(RegistrationStatus.REGISTERED);
                if (reg.getAttendedAt() == null) reg.setAttendedAt(now);
                reg.setCompletedAt(null);
                reg.setCompletedBy(null);
            }
            case UPCOMING, ACTIVE -> {
                reg.setStatus(RegistrationStatus.REGISTERED);
                reg.setAttendedAt(null);
                reg.setCompletedAt(null);
                reg.setCompletedBy(null);
            }
        }
        registrationRepository.saveAndFlush(reg);
        statusChangeRepository.save(BookingStatusChange.builder()
                .classRegistration(reg).fromStatus(current.name()).toStatus(target.name())
                .actor(userRepository.getReferenceById(adminUserId)).reason(trim(reason)).build());
        auditLog.record("classRegistration.adminStatus", "registrationId", reg.getId(),
                "from", current.name(), "to", target.name(), "adminUserId", adminUserId);
        return detailOf(reg);
    }

    @Transactional
    public AdminBookingDetail refund(Long registrationId, String reason, Long adminUserId) {
        ClassRegistration reg = lock(registrationId);
        if (!closedByAdmin(reg)) {
            throw new ConflictException("Only a class place an admin cancelled or marked as a no-show is refunded here.");
        }
        if (reg.getAdminRefundedAt() != null) {
            throw new ConflictException("This class place has already been refunded.");
        }
        if (reg.isExternal()) {
            throw new ConflictException("An external place was never paid through FitLink, so there is nothing to refund.");
        }
        if (!refundable(reg)) {
            throw new ConflictException("Nothing was paid for this class place that FitLink can return.");
        }
        BigDecimal money = paymentService.refundPortionOfClassPayment(reg.getId(), FULL_REFUND);
        if (money.signum() > 0) {
            earningsCreditService.moveClient(reg.getClient(), money);
            creditNotifier.credited(reg.getClient().getUser().getId(), money, "an admin refunded your class place");
        }
        promoRedemptionService.providerCancelled(PromoContextType.CLASS, reg.getId());
        reg.setAdminRefundedAt(LocalDateTime.now());
        reg.setAdminRefundAmount(money);
        registrationRepository.save(reg);
        statusChangeRepository.save(BookingStatusChange.builder()
                .classRegistration(reg).fromStatus(BookingLifecycleStatus.of(reg).name()).toStatus("REFUNDED")
                .actor(userRepository.getReferenceById(adminUserId))
                .reason(reason == null || reason.isBlank() ? "EGP " + money : trim(reason)).build());
        auditLog.record("classRegistration.adminRefund", "registrationId", reg.getId(), "amount", money,
                "adminUserId", adminUserId);
        return detailOf(reg);
    }

    // ── the transitions ──────────────────────────────────────────────────────

    private void cancel(ClassRegistration reg, LocalDateTime now) {
        reg.setStatus(RegistrationStatus.CANCELLED);
        reg.setCancelledAt(now);
        reg.setCancelledBy(ADMIN);
        ClassSchedule schedule = scheduleRepository.findByIdForUpdate(reg.getClassSchedule().getId()).orElseThrow();
        schedule.setAvailableSlots(schedule.getAvailableSlots() + 1);
        scheduleRepository.save(schedule);
        if (start(schedule).isAfter(now)) {
            eventPublisher.publishEvent(new ClassSpotFreedEvent(schedule.getId()));
        }
        Map<String, String> params = Map.of("class", String.valueOf(schedule.getClassName()),
                "date", String.valueOf(schedule.getClassDate()),
                "client", String.valueOf(reg.holderName()));
        // An external attendee has no FitLink account to tell; the gym is told.
        if (!reg.isExternal()) {
            notificationService.notify(reg.getClient().getUser().getId(), "Class place cancelled",
                    "FitLink cancelled your place in \"" + schedule.getClassName() + "\" on " + schedule.getClassDate() + ".",
                    "class.cancelledByAdminClient", params);
        }
        if (schedule.getGym() != null && schedule.getGym().getManager() != null) {
            notificationService.notify(schedule.getGym().getManager().getId(), "Class place cancelled",
                    "FitLink cancelled " + reg.holderName() + "'s place in \""
                            + schedule.getClassName() + "\" on " + schedule.getClassDate() + ".",
                    "class.cancelledByAdminGym", params);
        }
    }

    private void noShow(ClassRegistration reg, LocalDateTime now) {
        reg.setStatus(RegistrationStatus.NO_SHOW);
        reg.setNoShowAt(now);
        // A record only: no FitLink client to strike or tell.
        if (reg.isExternal()) return;
        ClientProfile client = clientProfileRepository.findByIdForUpdate(reg.getClient().getId()).orElseThrow();
        client.setNoShowStrikes(client.getNoShowStrikes() + 1);
        clientProfileRepository.save(client);
        ClassSchedule schedule = reg.getClassSchedule();
        notificationService.notify(client.getUser().getId(), "Marked as a no-show",
                "Your place in \"" + schedule.getClassName() + "\" on " + schedule.getClassDate()
                        + " was marked as a no-show.",
                "class.noShowClient", Map.of("class", String.valueOf(schedule.getClassName()),
                        "date", String.valueOf(schedule.getClassDate())));
    }

    // ── reading ──────────────────────────────────────────────────────────────

    private ClassRegistration lock(Long registrationId) {
        return registrationRepository.findByIdForUpdate(registrationId)
                .filter(r -> r.getStatus() != RegistrationStatus.FULL)
                .orElseThrow(() -> new ResourceNotFoundException("Class registration not found: " + registrationId));
    }

    private static LocalDateTime start(ClassSchedule s) {
        return s.getClassDate().atTime(s.getStartTime());
    }

    private static boolean closedByAdmin(ClassRegistration r) {
        return r.getStatus() == RegistrationStatus.NO_SHOW
                || (r.getStatus() == RegistrationStatus.CANCELLED && ADMIN.equals(r.getCancelledBy()));
    }

    private boolean refundable(ClassRegistration r) {
        return paymentRepository.findByClassRegistrationId(r.getId()).map(AdminClassRegistrationService::carried)
                .orElse(BigDecimal.ZERO).signum() > 0;
    }

    private static BigDecimal carried(Payment p) {
        if (p.getStatus() != PaymentStatus.COMPLETED) return BigDecimal.ZERO;
        return nz(p.getCoachPayoutAmount()).add(nz(p.getGymPayoutAmount()));
    }

    private AdminBookingRow row(ClassRegistration r, LocalDateTime now) {
        ClassSchedule s = r.getClassSchedule();
        var coach = s.getCoachProfile();
        BookingLifecycleStatus lifecycle = BookingLifecycleStatus.of(r, now);
        return new AdminBookingRow(
                r.getId(),
                r.isExternal() ? null : r.getClient().getId(), r.holderName(),
                coach != null ? coach.getId() : null, coach != null ? coach.getUser().getFullName() : null,
                s.getGym().getId(), s.getGym().getBusinessName(),
                // Still CLASS for an external place: the row is a class place,
                // and bookingSource says whose.
                "CLASS", s.getClassName(), "IN_PERSON",
                start(s), s.getClassDate().atTime(s.getEndTime()),
                lifecycle.name(),
                ClassRegistrationServiceImpl.amountDue(r),
                r.getPaymentMethod() != null ? r.getPaymentMethod().name() : null,
                r.getPaymentConfirmationStatus() != null ? r.getPaymentConfirmationStatus().name() : null,
                r.getAttendedAt(), r.getCompletedAt(), r.getCompletedBy(),
                r.getCancelledAt(), r.getCancelledBy(), r.getNoShowAt(),
                r.getAdminRefundedAt(), r.getAdminRefundAmount(),
                (r.isExternal() ? com.example.fitlink.booking.service.AdminBookingService.EXTERNAL_TARGETS
                        : List.of(UPCOMING, ACTIVE, ATTENDED, COMPLETED, CANCELLED, NO_SHOW))
                        .stream().map(Enum::name).toList(),
                !r.isExternal() && closedByAdmin(r) && r.getAdminRefundedAt() == null && refundable(r),
                r.getBookingSource().name(),
                r.getBookingSource().clientType(),
                r.isExternal() ? r.getExternalClientPhone() : null);
    }

    private AdminBookingDetail detailOf(ClassRegistration r) {
        Payment payment = paymentRepository.findByClassRegistrationId(r.getId()).orElse(null);
        List<QrCredential> scans = credentialRepository.findUsedByClassRegistrationId(r.getId());
        QrCredential scan = scans.isEmpty() ? null : scans.get(0);
        var coach = r.getClassSchedule().getCoachProfile();
        List<StatusChangeRow> history = statusChangeRepository.findByClassRegistrationId(r.getId()).stream()
                .map(c -> new StatusChangeRow(c.getFromStatus(), c.getToStatus(),
                        c.getActor() != null ? c.getActor().getFullName() : null, c.getReason(), c.getChangedAt()))
                .toList();
        return new AdminBookingDetail(
                row(r, LocalDateTime.now()),
                null,
                r.getClientMembership() != null ? r.getClientMembership().getId() : null,
                payment != null ? payment.getId() : null,
                payment != null ? payment.getAmount() : null,
                payment != null ? payment.getStatus().name() : null,
                payment != null && payment.getSettlementStatus() != null ? payment.getSettlementStatus().name() : null,
                payment != null ? carried(payment) : BigDecimal.ZERO,
                scan != null ? scan.getUsedAt() : null,
                scan != null && scan.getUsedBy() != null ? scan.getUsedBy().getFullName() : null,
                r.isExternal() || r.getClient().getNoShowStrikes() == null ? 0 : r.getClient().getNoShowStrikes(),
                coach == null || coach.getCancellationStrikes() == null ? 0 : coach.getCancellationStrikes(),
                history);
    }

    private static BookingLifecycleStatus parse(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) return null;
        try {
            return BookingLifecycleStatus.valueOf(status.strip().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            throw new ConflictException("Unknown status: " + status);
        }
    }

    /** The lifecycle filter in SQL — the same rules as BookingLifecycleStatus.of. */
    private static Specification<ClassRegistration> spec(BookingLifecycleStatus lifecycle, LocalDate from,
                                                         LocalDate to, String q, LocalDateTime now) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            var status = root.get("status");
            var schedule = root.join("classSchedule");
            where.add(cb.notEqual(status, RegistrationStatus.FULL));
            if (lifecycle != null) {
                var attended = root.get("attendedAt");
                var date = schedule.<LocalDate>get("classDate");
                var startTime = schedule.<java.time.LocalTime>get("startTime");
                Predicate notStarted = cb.or(cb.greaterThan(date, now.toLocalDate()),
                        cb.and(cb.equal(date, now.toLocalDate()), cb.greaterThan(startTime, now.toLocalTime())));
                switch (lifecycle) {
                    case UPCOMING -> where.add(cb.and(cb.equal(status, RegistrationStatus.REGISTERED),
                            cb.isNull(attended), notStarted));
                    case ACTIVE -> where.add(cb.and(cb.equal(status, RegistrationStatus.REGISTERED),
                            cb.isNull(attended), cb.not(notStarted)));
                    case ATTENDED -> where.add(cb.and(cb.equal(status, RegistrationStatus.REGISTERED),
                            cb.isNotNull(attended)));
                    case COMPLETED -> where.add(cb.equal(status, RegistrationStatus.COMPLETED));
                    case CANCELLED -> where.add(cb.equal(status, RegistrationStatus.CANCELLED));
                    case NO_SHOW -> where.add(cb.equal(status, RegistrationStatus.NO_SHOW));
                }
            }
            if (from != null) where.add(cb.greaterThanOrEqualTo(schedule.get("classDate"), from));
            if (to != null) where.add(cb.lessThanOrEqualTo(schedule.get("classDate"), to));
            if (q != null && !q.isBlank()) {
                String term = q.strip();
                String like = "%" + term.toLowerCase(Locale.ROOT) + "%";
                // LEFT: an external attendee has no client account (phase_bq),
                // and is found by the name and phone the gym typed instead.
                var client = root.join("client", JoinType.LEFT).join("user", JoinType.LEFT);
                var gym = schedule.join("gym");
                var coach = schedule.join("coachProfile", JoinType.LEFT).join("user", JoinType.LEFT);
                List<Predicate> any = new ArrayList<>(List.of(
                        cb.like(cb.lower(client.get("fullName")), like),
                        cb.like(cb.lower(root.get("externalClientName")), like),
                        cb.like(root.get("externalClientPhone"), "%" + term + "%"),
                        cb.like(cb.lower(coach.get("fullName")), like),
                        cb.like(cb.lower(gym.get("businessName")), like),
                        cb.like(cb.lower(schedule.get("className")), like)));
                String digits = term.startsWith("#") ? term.substring(1) : term;
                if (digits.matches("\\d{1,18}")) any.add(cb.equal(root.get("id"), Long.valueOf(digits)));
                where.add(cb.or(any.toArray(Predicate[]::new)));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    private static String trim(String r) {
        if (r == null || r.isBlank()) return null;
        r = r.strip();
        return r.length() > 500 ? r.substring(0, 500) : r;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
