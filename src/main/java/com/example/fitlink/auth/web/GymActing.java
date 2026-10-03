package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.user.model.UserRole;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Whether the signed-in caller is a gym manager — i.e. a gym acting on one of
 * its affiliated coaches' calendars or packages, which {@link OwnershipGuard}
 * lets through for the coach's in-person business.
 *
 * <p>Online sessions are the coach's own business (owner, 2026-10-03): the gym
 * may not create, change or remove a coach's online slots, online working
 * hours or online packages. The ownership queries refuse the per-item routes;
 * the create routes check this, because the guard only sees the coach id.
 *
 * <p>Read from the security context, never passed in, so a caller cannot hand
 * the wrong one. No context (the nightly slot top-up) is not a gym.
 */
public final class GymActing {

    /** Shown when a gym tries to touch a coach's online sessions. */
    public static final String ONLINE_IS_COACHS =
            "Online sessions are the coach's own. Only the coach can schedule, change or remove them.";

    private GymActing() {}

    public static boolean isGymManager() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                && authentication.getPrincipal() instanceof AuthenticatedUser me
                && me.role() == UserRole.GYM_MANAGER;
    }
}
