package com.example.fitlink.common.util;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;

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
 * <p>A suspended person cannot sign in at all, so what they would do
 * themselves is refused at the door (AuthSessionService). This gate is for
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

    /** Nobody registers for a suspended gym's class or buys its membership. */
    public static void requireSellable(Gym gym) {
        if (isSuspended(gym)) {
            throw new ConflictException("This gym's account is suspended, so it can't take bookings "
                    + "or sales right now.");
        }
    }
}
