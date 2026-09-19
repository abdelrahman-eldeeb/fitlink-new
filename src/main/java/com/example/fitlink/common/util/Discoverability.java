package com.example.fitlink.common.util;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.common.exception.UnavailableAccountException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.user.model.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who can find a coach or gym (owner rule 2026-09-19, widened the same day):
 * one FitLink has approved and has not suspended. Anything else is left out of
 * every list and, opened by a link, is not found — for every viewer except
 * admin and the account itself. Other coaches and other gyms included: nobody
 * can do business with a suspended or unapproved account, and nobody needs its
 * pages to.
 *
 * <p>Three halves, because lists and pages are reached differently:
 * <ul>
 *   <li>search, recommendations, the gym directory, the class feed and open
 *       positions filter in their queries, for everyone;</li>
 *   <li>a page addressed by id — a coach or gym and every read under it
 *       (slots, packages, ratings, pricing, portfolio, certifications,
 *       classes, tiers, positions, a gym's coaches and their packages) — is
 *       refused with 404 by DiscoverabilityGuard, and a class by
 *       ClassScheduleService;</li>
 *   <li>a live gym's coach list and coach packages leave out an unlisted coach
 *       for everyone but that gym and admin.</li>
 * </ul>
 *
 * <p>Who still sees an unlisted account ({@link #mayView}): admin; the account
 * itself (in practice an unapproved one — a suspended account's sessions are
 * refused at sign-in); and, for a coach, the gym that employs them — its own
 * roster. A client's own bookings, packages, memberships and class places are
 * reached through the client, not through the coach or gym, and are not
 * touched: they carry the names they need.
 *
 * <p>404 rather than an "unavailable" page: the account is simply not there,
 * which is what search already says, and it answers the same for an id that
 * never existed. The app words it as "no longer available".
 *
 * <p>Suspension is SuspensionGate's (users.status); approval is ApprovalGate's.
 * This only decides visibility — selling is refused by those two.
 *
 * <p>Since the interactions rule (owner, 2026-09-19) the same applies to every
 * write addressed by coach or gym id, and a suspended <em>client</em> addressed
 * by id is not found either, for anyone but admin and themselves
 * ({@link #requireVisibleClient}). Writes that name a record a suspended
 * account is party to are SuspendedParties'. The 404 carries a code naming the
 * kind of account (UnavailableAccountException).
 */
@Component
@RequiredArgsConstructor
public class Discoverability {

    private final GymRepository gymRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final ClientProfileRepository clientProfileRepository;

    /** For anything addressed by gym id — DiscoverabilityGuard. */
    @Transactional(readOnly = true)
    public void requireVisibleGym(Long gymId) {
        gymRepository.findById(gymId).ifPresent(Discoverability::requireVisible);
    }

    /** For anything addressed by coach id — DiscoverabilityGuard. */
    @Transactional(readOnly = true)
    public void requireVisibleCoach(Long coachProfileId) {
        coachProfileRepository.findById(coachProfileId).ifPresent(Discoverability::requireVisible);
    }

    /**
     * For anything addressed by client id — DiscoverabilityGuard. A client has
     * no approval, only suspension, and nobody browses clients, so this is the
     * one rule: a suspended client is there for admin and themselves only
     * (owner rule 2026-09-19, interactions).
     */
    @Transactional(readOnly = true)
    public void requireVisibleClient(Long clientProfileId) {
        clientProfileRepository.findById(clientProfileId).ifPresent(Discoverability::requireVisible);
    }

    public static void requireVisible(ClientProfile client) {
        if (!SuspensionGate.isSuspended(client.getUser())) return;
        AuthenticatedUser me = viewer();
        if (me != null && (me.isAdmin() || client.getUser().getId().equals(me.userId()))) return;
        throw UnavailableAccountException.client();
    }

    public static boolean listed(CoachProfile coach) {
        return coach.getApprovalStatus() == ApprovalStatus.APPROVED && !SuspensionGate.isSuspended(coach);
    }

    public static boolean listed(Gym gym) {
        return gym.getApprovalStatus() == ApprovalStatus.APPROVED && !SuspensionGate.isSuspended(gym);
    }

    /** Listed, or the viewer is admin, the coach, or the gym that employs them. */
    public static boolean mayView(CoachProfile coach) {
        if (listed(coach)) return true;
        AuthenticatedUser me = viewer();
        if (me == null) return false;
        if (me.isAdmin() || coach.getUser().getId().equals(me.userId())) return true;
        Gym employer = coach.getAffiliatedGym();
        return me.role() == UserRole.GYM_MANAGER && employer != null && managedBy(employer, me);
    }

    /** Listed, or the viewer is admin or the gym itself. */
    public static boolean mayView(Gym gym) {
        if (listed(gym)) return true;
        AuthenticatedUser me = viewer();
        return me != null && (me.isAdmin() || managedBy(gym, me));
    }

    /** A class taken off a suspended coach (ClassSchedule.needsNewCoach) is
     *  listed only to its gym and admin until the gym assigns another. */
    public static boolean mayList(ClassSchedule schedule) {
        if (!Boolean.TRUE.equals(schedule.getNeedsNewCoach())) return true;
        AuthenticatedUser me = viewer();
        return me != null && (me.isAdmin() || managedBy(schedule.getGym(), me));
    }

    /** A class that finished still waiting for a new coach opens only to the
     *  gym, admin, and a client who held a place in it (owner decision
     *  2026-09-19). {@code heldPlace} is asked with the viewer's user id. */
    public static boolean mayOpenFinished(ClassSchedule schedule, java.util.function.Predicate<Long> heldPlace) {
        AuthenticatedUser me = viewer();
        if (me == null) return false;
        if (me.isAdmin() || managedBy(schedule.getGym(), me)) return true;
        return me.role() == UserRole.CLIENT && heldPlace.test(me.userId());
    }

    public static void requireVisible(CoachProfile coach) {
        if (!mayView(coach)) {
            throw UnavailableAccountException.coach();
        }
    }

    public static void requireVisible(Gym gym) {
        if (!mayView(gym)) {
            throw UnavailableAccountException.gym();
        }
    }

    private static boolean managedBy(Gym gym, AuthenticatedUser me) {
        return gym.getManager() != null && gym.getManager().getId().equals(me.userId());
    }

    /** Who is asking; null for nobody signed in. */
    private static AuthenticatedUser viewer() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser me ? me : null;
    }
}
