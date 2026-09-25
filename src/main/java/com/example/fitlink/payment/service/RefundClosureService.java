package com.example.fitlink.payment.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.booking.service.AdminBookingService;
import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.service.AdminClassRegistrationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * A refunded thing does not stay usable (owner, 2026-09-25). When the client
 * gets <b>all</b> of their money back — admin's Send to client emptying a
 * payment, or a 100% dispute refund — what they paid for ends:
 * <ul>
 *   <li>a booking still live (upcoming, active, attended) is cancelled by admin,
 *       through AdminBookingService's own cancel: slot freed, both sides told,
 *       history row, no strike;</li>
 *   <li>a class place still REGISTERED, the same through
 *       AdminClassRegistrationService;</li>
 *   <li>a package or membership expires now — every usability check (booking,
 *       class, QR pass, directory) reads the expiry — and the live bookings and
 *       class places it covered are cancelled with it.</li>
 * </ul>
 * Something already COMPLETED, NO_SHOW or CANCELLED is history and is left
 * alone. A partial refund changes nothing: the client still has paid-for use.
 *
 * <p>Joins the refund's transaction ({@code MANDATORY}): the entitlement ends
 * exactly when, and only if, the money went back.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class RefundClosureService {

    private static final String REASON = "Refunded in full";

    private final AdminBookingService adminBookingService;
    private final AdminClassRegistrationService adminClassRegistrationService;
    private final BookingRepository bookingRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClientPackageRepository clientPackageRepository;
    private final ClientMembershipRepository clientMembershipRepository;
    private final NotificationService notificationService;
    private final AuditLog auditLog;

    /** No-op unless the payment is REFUNDED (every piastre went back). */
    public void closeIfFullyRefunded(Payment payment) {
        if (payment == null || payment.getStatus() != PaymentStatus.REFUNDED) return;
        if (payment.getBooking() != null) {
            closeBooking(payment.getBooking());
        } else if (payment.getClassRegistration() != null) {
            closeClassPlace(payment.getClassRegistration());
        } else if (payment.getClientPackage() != null) {
            closePackage(payment.getClientPackage());
        }
    }

    public void closeBooking(Booking booking) {
        if (booking.getStatus() != BookingStatus.CONFIRMED) return;   // completed / no-show / cancelled: history
        adminBookingService.setStatus(booking.getId(), "CANCELLED", REASON, actor());
    }

    public void closeClassPlace(ClassRegistration registration) {
        if (registration.getStatus() != RegistrationStatus.REGISTERED) return;
        adminClassRegistrationService.setStatus(registration.getId(), "CANCELLED", REASON, actor());
    }

    public void closePackage(ClientPackage clientPackage) {
        LocalDateTime now = LocalDateTime.now();
        if (clientPackage.getExpiresAt() == null || clientPackage.getExpiresAt().isAfter(now)) {
            clientPackage.setExpiresAt(now);
            clientPackageRepository.saveAndFlush(clientPackage);
        }
        for (Booking b : bookingRepository.findByClientPackage_IdAndStatus(clientPackage.getId(), BookingStatus.CONFIRMED)) {
            closeBooking(b);
        }
        notifyClient(clientPackage.getClient() == null ? null : clientPackage.getClient().getUser().getId(),
                "Package closed", "Your package " + clientPackage.getCoachPackage().getName()
                        + " was refunded in full and is no longer active.",
                "package.closedRefunded", Map.of("name", String.valueOf(clientPackage.getCoachPackage().getName())));
        auditLog.record("refund.closedPackage", "clientPackageId", clientPackage.getId(), "adminUserId", actor());
    }

    public void closeMembership(ClientMembership membership) {
        LocalDateTime now = LocalDateTime.now();
        if (membership.getExpiresAt() == null || membership.getExpiresAt().isAfter(now)) {
            membership.setExpiresAt(now);
            clientMembershipRepository.saveAndFlush(membership);
        }
        for (Booking b : bookingRepository.findByClientMembership_IdAndStatus(membership.getId(), BookingStatus.CONFIRMED)) {
            closeBooking(b);
        }
        for (ClassRegistration r : classRegistrationRepository.findByClientMembership_IdAndStatus(
                membership.getId(), RegistrationStatus.REGISTERED)) {
            closeClassPlace(r);
        }
        notifyClient(membership.getClient() == null ? null : membership.getClient().getUser().getId(),
                "Membership closed", "Your membership at " + membership.getGym().getBusinessName()
                        + " was refunded in full and is no longer active.",
                "membership.closedRefunded", Map.of("gym", String.valueOf(membership.getGym().getBusinessName())));
        auditLog.record("refund.closedMembership", "clientMembershipId", membership.getId(), "adminUserId", actor());
    }

    private void notifyClient(Long userId, String title, String body, String key, Map<String, String> params) {
        if (userId != null) notificationService.notify(userId, title, body, key, params);
    }

    /** The admin who refunded — the one who ends it. Refunds are admin actions. */
    private static Long actor() {
        Long id = FinancialLedgerService.actorUserId();
        if (id == null) throw new IllegalStateException("A full refund must be made by a signed-in admin.");
        return id;
    }
}
