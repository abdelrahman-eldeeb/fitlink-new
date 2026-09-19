package com.example.fitlink.user.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.workinghours.model.DeliveryMode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Map;

/**
 * US-35b — when a coach or gym is suspended (manually by an admin, or
 * automatically via the report threshold), their upcoming confirmed
 * bookings/class registrations shouldn't just sit there unresolved. This
 * cancels them and refunds affected clients so they aren't left financially
 * impacted by a provider who can no longer serve them.
 *
 * <p>Two owner decisions (2026-09-19) reach past the suspended account itself:
 * <ul>
 *   <li>a suspended <b>gym</b> takes its coaches' in-person training with it —
 *       their upcoming in-person bookings are cancelled and refunded here, and
 *       SuspensionGate refuses new ones while it lasts. Online is untouched and
 *       the coaches are not suspended;</li>
 *   <li>a suspended <b>coach</b> loses their upcoming classes: each is
 *       unassigned and marked as needing a new coach, which hides it from
 *       clients until the gym assigns one. Places already taken are kept.</li>
 * </ul>
 * Neither is undone by reinstatement: cancelled stays cancelled, and the gym
 * decides who teaches.
 *
 * <p>Packages and memberships themselves are never touched here: whatever a
 * client already holds with a suspended coach or gym carries on, and expires
 * when it would have (owner decision 2026-09-19). Only new sales are refused.
 */
@Service
@RequiredArgsConstructor
public class SuspensionCascadeService {

    /** A full refund; see ClassScheduleServiceImpl for the same constant. */
    private static final BigDecimal FULL_REFUND = new BigDecimal("100");

    private final CoachProfileRepository coachProfileRepository;
    private final com.example.fitlink.payment.service.EarningsCreditService earningsCreditService;
    private final GymRepository gymRepository;
    private final BookingRepository bookingRepository;
    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final ClassScheduleRepository classScheduleRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final PaymentService paymentService;
    private final com.example.fitlink.auth.service.AuthSessionService authSessionService;
    private final com.example.fitlink.pkg.service.ClientPackageService clientPackageService;
    private final PromoRedemptionService promoRedemptionService;
    private final com.example.fitlink.schedule.service.LateCancellationFees lateCancellationFees;
    private final NotificationService notificationService;

    @Transactional
    public void cascadeForUser(User user) {
        // First, and for everyone regardless of role. A suspension that leaves
        // the account's sessions alive suspends nothing — the person keeps a
        // working credential and carries on until it happens to expire. This is
        // the line that makes the rest of the cascade mean something.
        authSessionService.revokeAllForUser(user.getId(), "Account suspended");

        if (user.getRole() == UserRole.COACH) {
            coachProfileRepository.findByUserId(user.getId()).ifPresent(this::cascadeForCoach);
        } else if (user.getRole() == UserRole.GYM_MANAGER) {
            gymRepository.findByManagerId(user.getId()).ifPresent(this::cascadeForGym);
        }
    }

    private void cascadeForCoach(CoachProfile coach) {
        LocalDateTime now = LocalDateTime.now();
        for (Booking booking : bookingRepository.findByCoachIdOrderByScheduledStartDesc(coach.getId())) {
            if (booking.getStatus() == BookingStatus.CONFIRMED && booking.getScheduledStart().isAfter(now)) {
                // The coach cancelling the session, as far as a group session's
                // late canceller is concerned; before this booking is cancelled.
                lateCancellationFees.onCoachSuspension(booking.getAvailabilitySlot());
                cancelAndRefundBooking(booking);
            }
        }
        unassignUpcomingClasses(coach);
    }

    /**
     * Their classes are the gym's to restaff. Unassigned the way the gym's own
     * unassign does it — coach and assignment status cleared — plus the flag
     * that keeps the class off sale meanwhile. A class already started or
     * taught stays theirs: that is history.
     */
    private void unassignUpcomingClasses(CoachProfile coach) {
        String coachName = coach.getUser().getFullName();
        for (ClassSchedule schedule : classScheduleRepository.findNotStartedForCoach(
                coach.getId(), LocalDate.now(), LocalTime.now())) {
            if (!Boolean.TRUE.equals(schedule.getIsActive())) continue;
            schedule.setCoachProfile(null);
            schedule.setCoachAssignmentStatus(null);
            schedule.setNeedsNewCoach(true);
            classScheduleRepository.save(schedule);

            User manager = schedule.getGym().getManager();
            if (manager == null) continue;
            notificationService.notify(manager.getId(), "Class needs a new coach",
                    coachName + " was suspended, so \"" + schedule.getClassName() + "\" on "
                            + schedule.getClassDate() + " has no coach. It's hidden from clients until "
                            + "you assign another one; the places already taken are kept.",
                    "class.coachSuspended", Map.of(
                            "coach", String.valueOf(coachName),
                            "class", String.valueOf(schedule.getClassName()),
                            "date", String.valueOf(schedule.getClassDate())));
        }
    }

    private void cancelAndRefundBooking(Booking booking) {
        booking.setStatus(BookingStatus.CANCELLED);
        bookingRepository.save(booking);
        availabilitySlotRepository.unBookByBookingId(booking.getId());
        // Cancelled on the provider's account, so any promo use comes back.
        promoRedemptionService.providerCancelled(PromoContextType.BOOKING, booking.getId());

        // Package/membership-funded bookings never charged this specific
        // session (a package session comes off only when the booking's code is
        // scanned), so there's nothing to refund - cancelling it is already the
        // full "return". A code scanned early, before the start, already took
        // its session: that one is handed back.
        if (booking.getClientPackage() != null) {
            clientPackageService.returnSessionIfScanned(booking);
        }
        if (booking.getClientPackage() == null && booking.getClientMembership() == null) {
            // Refund what was actually paid, by reversing the payment itself.
            // This used to credit the list price and leave the payment HELD, so
            // the escrow still funded a payout to the suspended coach — 1000
            // paid out of a 500 payment (re-verification 2026-09-18, RV-01). It
            // also credited an unpaid cash booking. Zero when nothing was paid.
            BigDecimal refunded = paymentService.refundPortionOfSessionPayment(booking, FULL_REFUND);
            if (refunded.signum() > 0) {
                // §0.2a 2 — moved in the database, not read-modify-write.
                earningsCreditService.moveClient(booking.getClient(), refunded);
            }
        }
    }

    private void cascadeForGym(Gym gym) {
        LocalDateTime now = LocalDateTime.now();
        pauseCoachesInPersonTraining(gym, now);
        for (ClassSchedule schedule : classScheduleRepository
                .findByGymIdAndClassDateGreaterThanEqualOrderByClassDateAscStartTimeAsc(
                        gym.getId(), LocalDate.now(), java.time.LocalTime.MIN)) {
            if (LocalDateTime.of(schedule.getClassDate(), schedule.getStartTime()).isAfter(now)) {
                cancelAndRefundRegistrations(schedule);
            }
        }
    }

    /**
     * The gym's floor is what in-person means for its coaches, so their
     * upcoming one-off in-person sessions are off — cancelled on the
     * provider's side exactly as a coach suspension cancels them (full refund,
     * promo use back, a group session's late cancellers' kept halves
     * returned). In person is the slot's delivery mode: anything but ONLINE.
     * Online bookings stay, and so do sessions drawn from a package or
     * membership the client already holds: those purchases carry on (owner
     * decision 2026-09-19), and the package books new ones (SuspensionGate).
     */
    private void pauseCoachesInPersonTraining(Gym gym, LocalDateTime now) {
        for (CoachProfile coach : coachProfileRepository.findByAffiliatedGymId(gym.getId())) {
            String coachName = coach.getUser().getFullName();
            for (Booking booking : bookingRepository.findByCoachIdOrderByScheduledStartDesc(coach.getId())) {
                if (booking.getStatus() != BookingStatus.CONFIRMED
                        || !booking.getScheduledStart().isAfter(now)
                        || booking.getAvailabilitySlot().getDeliveryMode() == DeliveryMode.ONLINE
                        || booking.getClientPackage() != null
                        || booking.getClientMembership() != null) continue;
                lateCancellationFees.onCoachSuspension(booking.getAvailabilitySlot());
                cancelAndRefundBooking(booking);
                notificationService.notify(booking.getClient().getUser().getId(), "Session cancelled",
                        "Your in-person session with " + coachName + " on "
                                + booking.getScheduledStart().toLocalDate() + " was cancelled because "
                                + "their gym is suspended. Anything you paid for it has been refunded.",
                        "booking.cancelledGymSuspended", Map.of(
                                "coach", String.valueOf(coachName),
                                "date", String.valueOf(booking.getScheduledStart().toLocalDate())));
            }
            // Told whether or not anything was cancelled: their in-person
            // selling has stopped, and the app says why.
            notificationService.notify(coach.getUser().getId(), "In-person training paused",
                    gym.getBusinessName() + " is suspended, so your in-person training is paused and your "
                            + "upcoming paid in-person sessions were cancelled and refunded. Sessions from "
                            + "packages and memberships clients already hold carry on, and online training "
                            + "carries on as normal.",
                    "account.gymSuspendedInPersonPaused", Map.of("gym", String.valueOf(gym.getBusinessName())));
        }
    }

    private void cancelAndRefundRegistrations(ClassSchedule schedule) {
        // The gym cancelling the class, as far as a late canceller's kept half
        // is concerned; before the loop, which it counts.
        lateCancellationFees.onGymCancellation(schedule);
        for (ClassRegistration reg : classRegistrationRepository.findByClassScheduleId(schedule.getId())) {
            if (reg.getStatus() != RegistrationStatus.REGISTERED) continue;
            reg.setStatus(RegistrationStatus.CANCELLED);
            classRegistrationRepository.save(reg);
            promoRedemptionService.providerCancelled(PromoContextType.CLASS, reg.getId());

            // Same rule as a gym deactivating a class by hand: reverse the
            // payment, then credit the client the sum that actually came back.
            // The class's list price is not that sum whenever a promo code or a
            // covering membership was involved, and crediting it would mint
            // money the gym never received.
            BigDecimal refund = paymentService.refundPortionOfClassPayment(reg.getId(), FULL_REFUND);
            if (refund.compareTo(BigDecimal.ZERO) > 0) {
                ClientProfile client = reg.getClient();
                earningsCreditService.moveClient(client, refund);
            }
        }
    }
}
