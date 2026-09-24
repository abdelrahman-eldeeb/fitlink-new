package com.example.fitlink.common.util;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.workinghours.model.DeliveryMode;

/**
 * No suspended account gets anything out of the app (owner rule 2026-09-18,
 * round 2).
 *
 * <p>"Suspended" is one thing for every role: {@code users.status =
 * SUSPENDED}, set by an admin (for a time or indefinitely) or automatically
 * after too many reports, lifted by an admin or when {@code suspended_until}
 * passes. A coach is suspended through their user, a gym through its
 * manager's. That is separate from a coach's or gym's approval status
 * (ApprovalGate), which is whether FitLink ever let them in — and from a
 * client's debt (ClientDebtGuard), which blocks spending but is not a
 * suspension.
 *
 * <p>A suspended person cannot sign in, so what they would do themselves is
 * refused at the door (AuthSessionService) — except a suspended coach or gym,
 * who signs in to the QR scanner alone (SuspendedAccountAccess,
 * SuspendedScannerPolicy; owner decision 2026-09-19). This gate is for
 * what <em>other</em> people's actions would hand them: being booked or bought
 * from, being paid out, points, perks, referral bonuses.
 *
 * <p>Over HTTP, most of those are now refused before they get here, as not
 * found (DiscoverabilityGuard and SuspendedParties, owner rule 2026-09-19:
 * no interaction with a suspended account). These checks stay behind that —
 * for the paths that reach a service without a request, and in case a route
 * is ever exempted by mistake.
 */
public final class SuspensionGate {

    private SuspensionGate() {}

    public static boolean isSuspended(User user) {
        return user != null && user.getStatus() == UserStatus.SUSPENDED;
    }

    public static boolean isSuspended(CoachProfile coach) {
        return coach != null && isSuspended(coach.getUser());
    }

    public static boolean isSuspended(Gym gym) {
        return gym != null && isSuspended(gym.getManager());
    }

    /** Nobody books or buys from a suspended coach. Reached through
     *  ApprovalGate.requireSellable, which every such path already calls. */
    public static void requireSellable(CoachProfile coach) {
        if (isSuspended(coach)) {
            throw new ConflictException("This coach's account is suspended, so they can't be booked "
                    + "or bought from right now.");
        }
    }

    /**
     * A suspended gym takes its coaches' in-person training with it (owner
     * decision 2026-09-19): the gym's floor is what in-person means for an
     * affiliated coach. Their online training is theirs and carries on, and the
     * coach is not suspended. Derived from the gym's status every time, so
     * reinstating the gym re-opens it with nothing to undo.
     */
    public static boolean inPersonPaused(CoachProfile coach) {
        return coach != null && isSuspended(coach.getAffiliatedGym());
    }

    /** An in-person slot — its delivery mode — is not booked, or moved into,
     *  while the coach's gym is suspended. An online one is. */
    public static void requireSellable(AvailabilitySlot slot) {
        if (slot.getDeliveryMode() != DeliveryMode.ONLINE) requireInPersonSellable(slot.getCoach());
    }

    /**
     * The same, except for a session drawn from a package the client already
     * holds: that is not a sale, and what was bought before the suspension
     * carries on (owner decision 2026-09-19). Whether the package really is
     * theirs and covers the slot stays ClientPackageService.requireValidCredit's.
     */
    public static void requireSellable(AvailabilitySlot slot, boolean fromHeldPackage) {
        if (!fromHeldPackage) requireSellable(slot);
    }

    /** For an in-person package, and for the slot check above. */
    public static void requireInPersonSellable(CoachProfile coach) {
        if (inPersonPaused(coach)) {
            throw new ConflictException("This coach's gym is suspended, so in-person training with them is "
                    + "paused. Online sessions and packages are still available, and a package you "
                    + "already hold can still be used.");
        }
    }

    /** A class taken off a suspended coach takes no places until the gym
     *  assigns another one (ClassSchedule.needsNewCoach). Its waitlist stays
     *  open (owner decision 2026-09-19; WaitlistServiceImpl). */
    public static void requireStaffed(ClassSchedule schedule) {
        if (schedule.getCancelledNoCoachAt() != null) {
            throw new ConflictException("This class was cancelled because the gym had no coach for it.");
        }
        if (Boolean.TRUE.equals(schedule.getNeedsNewCoach())) {
            throw new ConflictException("This class is waiting for the gym to assign a new coach, so it "
                    + "isn't taking registrations right now. Join the waitlist to be offered a place "
                    + "once it has one.");
        }
        // No coach inside the last two hours: it is about to be cancelled
        // (ClassNoCoachCancellationService), so taking money for it now would
        // only be taking money to hold.
        if (schedule.getCoachProfile() == null && !java.time.LocalDateTime.now().isBefore(
                schedule.getClassDate().atTime(schedule.getStartTime()).minusHours(
                        com.example.fitlink.schedule.service.ClassNoCoachCancellationService.HOURS_BEFORE_START))) {
            throw new ConflictException("This class has no coach and starts within "
                    + com.example.fitlink.schedule.service.ClassNoCoachCancellationService.HOURS_BEFORE_START
                    + " hours, so it isn't taking registrations.");
        }
    }

    /** Nobody registers for a suspended gym's class or buys its membership. */
    public static void requireSellable(Gym gym) {
        if (isSuspended(gym)) {
            throw new ConflictException("This gym's account is suspended, so it can't take bookings "
                    + "or sales right now.");
        }
    }
}
