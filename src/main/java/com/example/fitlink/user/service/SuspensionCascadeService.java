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
 * impacted by a provider who can no longer serve them — except sessions booked
 * from a package, which carry on (owner decision 2026-09-20).
 *
 * <p>Two owner decisions (2026-09-19) reach past the suspended account itself:
 * <ul>
 *   <li>a suspended <b>gym</b> takes its coaches' in-person training with it —
 *       their upcoming in-person bookings are cancelled and refunded here, and
 *       SuspensionGate refuses new ones while it lasts. Online is untouched and
 *       the coaches are not suspended;</li>
 *   <li>a suspended <b>coach</b> loses their upcoming classes: each is
 *       unassigned and marked as needing a new coach, which hides it from
 *       clients until the gym assigns one. Places already taken are kept, and
 *       their holders and its waitlist are told.</li>
 * </ul>
 * A suspended gym's hiring is withdrawn too (positions, invitations,
 * applications). Reinstatement puts back what can be put back (owner decision
 * 2026-09-20; onReinstated): the hiring reopens and the classes return to
 * their coach where the gym has not moved on. Cancelled stays cancelled.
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
    private final com.example.fitlink.schedule.service.ClassCoachChangeNotifier classCoachChangeNotifier;
    private final com.example.fitlink.gym.repository.GymPositionRepository gymPositionRepository;
    private final com.example.fitlink.gym.repository.CoachApplicationRepository coachApplicationRepository;
    private final com.example.fitlink.invitation.repository.GymInvitationRepository gymInvitationRepository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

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

    /**
     * The coach's upcoming one-off paid sessions are cancelled and refunded.
     * Sessions booked from a package carry on (owner decision 2026-09-20): the
     * package was bought before the suspension, and the suspended coach serves
     * them at the scanner, where a package session's own code is still
     * redeemed (SuspendedScannerPolicy).
     */
    private void cascadeForCoach(CoachProfile coach) {
        LocalDateTime now = LocalDateTime.now();
        for (Booking booking : bookingRepository.findByCoachIdOrderByScheduledStartDesc(coach.getId())) {
            // An external booking is the coach's own arrangement, outside
            // FitLink: nothing was sold here, so there is nothing to stop or
            // refund. It stays on the coach's calendar.
            if (booking.isExternal()) continue;
            if (booking.getStatus() == BookingStatus.CONFIRMED && booking.getScheduledStart().isAfter(now)
                    && booking.getClientPackage() == null) {
                // The coach cancelling the session, as far as a group session's
                // late canceller is concerned; before this booking is cancelled.
                // Not while a package session keeps it running.
                if (!packageSessionOn(booking)) {
                    lateCancellationFees.onCoachSuspension(booking.getAvailabilitySlot());
                }
                cancelAndRefundBooking(booking);
            }
        }
        unassignUpcomingClasses(coach);
    }

    /** Whether a package session kept by the coach's suspension is on this booking's slot. */
    private boolean packageSessionOn(Booking booking) {
        return bookingRepository.findByAvailabilitySlotId(booking.getAvailabilitySlot().getId()).stream()
                .anyMatch(b -> b.getStatus() == BookingStatus.CONFIRMED && b.getClientPackage() != null);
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
            // Its clients, and anyone waiting for a place, are told the coach
            // is being replaced (owner decision 2026-09-19).
            classCoachChangeNotifier.beingReplaced(schedule, coach);
            schedule.setCoachProfile(null);
            schedule.setCoachAssignmentStatus(null);
            schedule.setNeedsNewCoach(true);
            // Whose it was, so their reinstatement can hand it back (phase_bm).
            schedule.setUnassignedSuspendedCoachId(coach.getId());
            classScheduleRepository.save(schedule);

            User manager = schedule.getGym().getManager();
            if (manager == null) continue;
            notificationService.notify(manager.getId(), "Class needs a new coach",
                    coachName + " was suspended, so \"" + schedule.getClassName() + "\" on "
                            + schedule.getClassDate() + " has no coach. Clients see it as \"coach being "
                            + "replaced\" and can only join its waitlist; the places already taken are kept. "
                            + "If it still has no coach 2 hours before it starts, it is cancelled automatically.",
                    "class.coachSuspended", Map.of(
                            "coach", String.valueOf(coachName),
                            "class", String.valueOf(schedule.getClassName()),
                            "date", String.valueOf(schedule.getClassDate())));
        }
    }

    private void cancelAndRefundBooking(Booking booking) {
        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(java.time.LocalDateTime.now());
        booking.setCancelledBy("SYSTEM");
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
        withdrawHiring(gym);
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
                if (booking.isExternal()
                        || booking.getStatus() != BookingStatus.CONFIRMED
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

    /**
     * A suspended gym interacts with no one (owner decision 2026-09-19), so
     * nothing of its hiring is left open for a coach to wait on: its open
     * positions close, and its pending invitations and the pending applications
     * to its positions are WITHDRAWN (phase_bj), each coach told. Accepted and
     * declined ones are history and stay. Each change is marked (phase_bm) so
     * that reinstatement gives back exactly this and nothing the gym did
     * (restoreHiring).
     */
    private void withdrawHiring(Gym gym) {
        String gymName = String.valueOf(gym.getBusinessName());
        LocalDateTime now = LocalDateTime.now();
        for (com.example.fitlink.gym.model.GymPosition position : gymPositionRepository.findByGymId(gym.getId())) {
            for (com.example.fitlink.gym.model.CoachApplication application : coachApplicationRepository
                    .findByGymPositionIdAndStatus(position.getId(),
                            com.example.fitlink.gym.model.ApplicationStatus.PENDING)) {
                application.setStatus(com.example.fitlink.gym.model.ApplicationStatus.WITHDRAWN);
                application.setWithdrawnBySuspension(true);
                application.setRespondedAt(now);
                coachApplicationRepository.save(application);
                notificationService.notify(application.getCoach().getUser().getId(), "Application withdrawn",
                        "Your application for '" + position.getTitle() + "' at " + gymName + " was withdrawn "
                                + "because the gym is suspended.",
                        "hiring.applicationWithdrawnGymSuspended",
                        Map.of("position", String.valueOf(position.getTitle()), "gym", gymName));
            }
            if (position.getStatus() == com.example.fitlink.gym.model.PositionStatus.OPEN) {
                position.setStatus(com.example.fitlink.gym.model.PositionStatus.CLOSED);
                position.setClosedBySuspension(true);
                gymPositionRepository.save(position);
            }
        }
        for (com.example.fitlink.invitation.model.GymInvitation invitation
                : gymInvitationRepository.findByGymId(gym.getId())) {
            if (invitation.getStatus() != com.example.fitlink.invitation.model.InvitationStatus.PENDING) continue;
            invitation.setStatus(com.example.fitlink.invitation.model.InvitationStatus.WITHDRAWN);
            invitation.setWithdrawnBySuspension(true);
            invitation.setRespondedAt(now);
            gymInvitationRepository.save(invitation);
            notificationService.notify(invitation.getCoach().getUser().getId(), "Invitation withdrawn",
                    gymName + "'s invitation to join them was withdrawn because the gym is suspended.",
                    "invitation.withdrawnGymSuspended", Map.of("gym", gymName));
        }
    }

    /**
     * The counterpart for reinstatement, called by whatever lifts a suspension
     * (admin, or the expiry job) — only when the account really was suspended.
     * Once reinstated, everything goes back to normal (owner decision
     * 2026-09-20), as far as it can:
     * <ul>
     *   <li>a coach gets back the classes their suspension took, where the gym
     *       has not moved on (restoreClasses);</li>
     *   <li>a gym's hiring reopens (restoreHiring), and its coaches are told
     *       in-person training is back — SuspensionGate derives that pause
     *       from the gym's status, so there it is only to say;</li>
     *   <li>whatever else the suspension blocked (selling, booking, listings,
     *       the scanner) is derived from the account's status and is back by
     *       itself.</li>
     * </ul>
     * Not restorable, and left as it is: cancelled bookings and class places
     * and the refunds and returned promo uses that went with them, and revoked
     * sign-in sessions (the person signs in again).
     */
    @Transactional
    public void onReinstated(User user) {
        if (user.getRole() == UserRole.COACH) {
            coachProfileRepository.findByUserId(user.getId()).ifPresent(this::restoreClasses);
            return;
        }
        if (user.getRole() != UserRole.GYM_MANAGER) return;
        gymRepository.findByManagerId(user.getId()).ifPresent(gym -> {
            restoreHiring(gym);
            for (CoachProfile coach : coachProfileRepository.findByAffiliatedGymId(gym.getId())) {
                notificationService.notify(coach.getUser().getId(), "In-person training is back",
                        gym.getBusinessName() + " is no longer suspended, so you can sell and run in-person "
                                + "training again. Sessions cancelled during the suspension stay cancelled.",
                        "account.gymReinstatedInPersonResumed",
                        Map.of("gym", String.valueOf(gym.getBusinessName())));
            }
        });
    }

    /**
     * A class this coach's suspension emptied goes back to them — only while
     * it is still waiting (the gym has not assigned anyone), still running
     * (active, not started) and at a gym they still coach for, which is what
     * assigning it would require. Otherwise the gym stays in charge and the
     * class keeps waiting. Either way the marker is cleared: decided once, per
     * suspension — unless the class was cancelled for having no coach, where
     * it stays as the record of who holds its money.
     */
    private void restoreClasses(CoachProfile coach) {
        LocalDateTime now = LocalDateTime.now();
        String coachName = String.valueOf(coach.getUser().getFullName());
        for (ClassSchedule schedule : classScheduleRepository.findByUnassignedSuspendedCoachId(coach.getId())) {
            // A class already cancelled for having no coach can never be given
            // back (inactive, and assignCoach refuses it), so the marker has no
            // restoring left to do — but it is the only record of the coach
            // whose share was paid out, which admin may still refund off them
            // (PaymentServiceImpl.coachToRefund). Clearing it would refund the
            // client off nobody.
            if (schedule.getCancelledNoCoachAt() == null) {
                schedule.setUnassignedSuspendedCoachId(null);
            }
            boolean giveBack = Boolean.TRUE.equals(schedule.getNeedsNewCoach())
                    && schedule.getCoachProfile() == null
                    && Boolean.TRUE.equals(schedule.getIsActive())
                    && LocalDateTime.of(schedule.getClassDate(), schedule.getStartTime()).isAfter(now)
                    && coach.getAffiliatedGym() != null
                    && coach.getAffiliatedGym().getId().equals(schedule.getGym().getId());
            if (!giveBack) {
                classScheduleRepository.save(schedule);
                continue;
            }
            schedule.setCoachProfile(coach);
            schedule.setCoachAssignmentStatus(com.example.fitlink.schedule.model.CoachAssignmentStatus.ACCEPTED);
            schedule.setNeedsNewCoach(false);
            classScheduleRepository.save(schedule);
            // Its people were told the coach was being replaced; now who
            // teaches it. And its waitlist, held while it had no coach, is
            // offered a free place the ordinary way — as assignCoach does.
            classCoachChangeNotifier.changed(schedule, null, coach);
            if (schedule.getAvailableSlots() > 0) {
                eventPublisher.publishEvent(
                        new com.example.fitlink.schedule.event.ClassSpotFreedEvent(schedule.getId()));
            }

            Map<String, String> params = Map.of("coach", coachName,
                    "class", String.valueOf(schedule.getClassName()),
                    "date", String.valueOf(schedule.getClassDate()));
            User manager = schedule.getGym().getManager();
            if (manager != null) {
                notificationService.notify(manager.getId(), "Class has its coach back",
                        coachName + " is no longer suspended, so \"" + schedule.getClassName() + "\" on "
                                + schedule.getClassDate() + " is theirs again and back on sale.",
                        "class.coachReinstated", params);
            }
            notificationService.notify(coach.getUser().getId(), "Class back in your schedule",
                    "\"" + schedule.getClassName() + "\" on " + schedule.getClassDate()
                            + " is yours again now your account is reinstated. It's in your upcoming classes.",
                    "class.returnedAfterReinstatement", params);
        }
    }

    /**
     * Undoes withdrawHiring, marker by marker. Positions it closed reopen.
     * Invitations and applications it withdrew are pending again, and their
     * coaches told — unless that no longer makes sense: the coach has since
     * joined a gym (or, for an invitation, stopped taking job offers), the
     * position is not open, or a live invitation for the same position exists.
     * Every marker is cleared either way: decided once, per suspension.
     */
    private void restoreHiring(Gym gym) {
        String gymName = String.valueOf(gym.getBusinessName());
        for (com.example.fitlink.gym.model.GymPosition position : gymPositionRepository.findByGymId(gym.getId())) {
            if (!Boolean.TRUE.equals(position.getClosedBySuspension())) continue;
            position.setClosedBySuspension(false);
            if (position.getStatus() == com.example.fitlink.gym.model.PositionStatus.CLOSED) {
                position.setStatus(com.example.fitlink.gym.model.PositionStatus.OPEN);
            }
            gymPositionRepository.save(position);
        }
        for (com.example.fitlink.gym.model.GymPosition position : gymPositionRepository.findByGymId(gym.getId())) {
            for (com.example.fitlink.gym.model.CoachApplication application : coachApplicationRepository
                    .findByGymPositionIdAndStatus(position.getId(),
                            com.example.fitlink.gym.model.ApplicationStatus.WITHDRAWN)) {
                if (!Boolean.TRUE.equals(application.getWithdrawnBySuspension())) continue;
                application.setWithdrawnBySuspension(false);
                boolean giveBack = position.getStatus() == com.example.fitlink.gym.model.PositionStatus.OPEN
                        && application.getCoach().getAffiliatedGym() == null;
                if (giveBack) {
                    application.setStatus(com.example.fitlink.gym.model.ApplicationStatus.PENDING);
                    application.setRespondedAt(null);
                }
                coachApplicationRepository.save(application);
                if (!giveBack) continue;
                notificationService.notify(application.getCoach().getUser().getId(), "Application pending again",
                        "Your application for '" + position.getTitle() + "' at " + gymName + " is pending "
                                + "again: the gym is no longer suspended.",
                        "hiring.applicationRestoredGymReinstated",
                        Map.of("position", String.valueOf(position.getTitle()), "gym", gymName));
            }
        }
        for (com.example.fitlink.invitation.model.GymInvitation invitation
                : gymInvitationRepository.findByGymId(gym.getId())) {
            if (invitation.getStatus() != com.example.fitlink.invitation.model.InvitationStatus.WITHDRAWN
                    || !Boolean.TRUE.equals(invitation.getWithdrawnBySuspension())) continue;
            invitation.setWithdrawnBySuspension(false);
            CoachProfile coach = invitation.getCoach();
            com.example.fitlink.gym.model.GymPosition position = invitation.getPosition();
            boolean giveBack = coach.getAffiliatedGym() == null
                    && !Boolean.TRUE.equals(coach.getBlockJobOffers())
                    && (position == null
                        || (position.getStatus() == com.example.fitlink.gym.model.PositionStatus.OPEN
                            && !gymInvitationRepository.existsLive(gym.getId(), coach.getId(), position.getId())));
            if (giveBack) {
                invitation.setStatus(com.example.fitlink.invitation.model.InvitationStatus.PENDING);
                invitation.setRespondedAt(null);
            }
            gymInvitationRepository.save(invitation);
            if (!giveBack) continue;
            notificationService.notify(coach.getUser().getId(), "Invitation open again",
                    gymName + " is no longer suspended, so its invitation to join them is open again. "
                            + "Open Hiring to accept or decline.",
                    "invitation.restoredGymReinstated", Map.of("gym", gymName));
        }
    }

    private void cancelAndRefundRegistrations(ClassSchedule schedule) {
        // The gym cancelling the class, as far as a late canceller's kept half
        // is concerned; before the loop, which it counts.
        lateCancellationFees.onGymCancellation(schedule);
        for (ClassRegistration reg : classRegistrationRepository.findByClassScheduleId(schedule.getId())) {
            if (reg.getStatus() != RegistrationStatus.REGISTERED) continue;
            reg.setStatus(RegistrationStatus.CANCELLED);
            reg.setCancelledAt(java.time.LocalDateTime.now());
            reg.setCancelledBy("SYSTEM");
            classRegistrationRepository.save(reg);
            // An external place closes with the class; there is nothing to refund.
            if (reg.isExternal()) continue;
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
