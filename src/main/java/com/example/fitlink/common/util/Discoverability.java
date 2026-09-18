package com.example.fitlink.common.util;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who a client can find (owner rule 2026-09-19): a coach or gym FitLink has
 * approved and has not suspended. Anything else is left out of every list a
 * client or a stranger can reach, and opened by a link it is not found.
 *
 * <p>Two halves, because lists and pages are reached differently:
 * <ul>
 *   <li>search, recommendations, the gym directory, the class feed and open
 *       positions filter in their queries, for everyone — discovery is for
 *       finding someone to do business with, and nobody can do business with
 *       a suspended or unapproved account;</li>
 *   <li>a page addressed by id — a coach, a gym, a class, a gym's classes,
 *       tiers, coaches and packages — is refused with 404 only when a client
 *       (or nobody signed in) is asking. Admin still sees everything, and a
 *       gym still sees its own roster, suspended coaches included.</li>
 * </ul>
 *
 * <p>404 rather than an "unavailable" page: to a client the account is simply
 * not there, which is what search already says, and it answers the same for
 * an id that never existed. The app words it as "no longer available".
 *
 * <p>Suspension is SuspensionGate's (users.status); approval is ApprovalGate's.
 * This only decides visibility — selling is refused by those two.
 */
@Component
@RequiredArgsConstructor
public class Discoverability {

    private final GymRepository gymRepository;

    /** For a list addressed by gym id — its classes, tiers, coaches, packages. */
    @Transactional(readOnly = true)
    public void requireVisibleGym(Long gymId) {
        gymRepository.findById(gymId).ifPresent(Discoverability::requireVisible);
    }

    public static boolean listed(CoachProfile coach) {
        return coach.getApprovalStatus() == ApprovalStatus.APPROVED && !SuspensionGate.isSuspended(coach);
    }

    public static boolean listed(Gym gym) {
        return gym.getApprovalStatus() == ApprovalStatus.APPROVED && !SuspensionGate.isSuspended(gym);
    }

    /** A client, or nobody signed in — the viewers who see listed accounts only. */
    public static boolean viewerSeesListedOnly() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser me)) {
            return true;
        }
        return me.role() == UserRole.CLIENT;
    }

    public static void requireVisible(CoachProfile coach) {
        if (viewerSeesListedOnly() && !listed(coach)) {
            throw new ResourceNotFoundException("This coach isn't available on FitLink.");
        }
    }

    public static void requireVisible(Gym gym) {
        if (viewerSeesListedOnly() && !listed(gym)) {
            throw new ResourceNotFoundException("This gym isn't available on FitLink.");
        }
    }
}
