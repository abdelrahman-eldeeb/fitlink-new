package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.repository.AccessLinkRepository;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;
import java.util.Set;
import java.util.function.LongPredicate;

/**
 * Stops an authenticated user acting as a different one.
 *
 * <h2>Why this is centralised</h2>
 * Nearly every endpoint here is shaped like {@code /api/clients/{id}/…} or
 * {@code /api/gyms/{id}/…} — the caller names the account to operate on.
 * Authentication alone fixes nothing: a signed-in client could still read
 * another client's health notes by changing a number in the URL. There are over
 * a hundred such endpoints, and guarding them one at a time is a hundred
 * chances to forget. Here, an endpoint that names an owner is guarded the
 * moment it exists — including ones written after this class.
 *
 * <h2>The three rules</h2>
 * <ol>
 *   <li><b>{@code userId} is always private.</b> Nobody browses somebody else's
 *       account by user id, so there is no legitimate case to carve out.</li>
 *   <li><b>Coaches and gyms are public to read, private to touch.</b> A client
 *       has to be able to see a coach's profile, prices and free slots in order
 *       to book — so a small allowlist of genuinely browsable GETs is open to
 *       any signed-in user, and everything else (earnings, pending payments,
 *       every write) belongs to the owner.</li>
 *   <li><b>Client data is reachable by the providers who serve that client,
 *       and no others.</b> Not by role — by relationship. A coach with a
 *       booking or package for this client gets in; the same coach gets nothing
 *       for a stranger. Role alone would mean one compromised coach account
 *       reads every client in the system.</li>
 * </ol>
 *
 * <h2>Resource ids, not just owner ids</h2>
 * Some paths name a record without saying whose it is —
 * {@code /api/bookings/847} is which booking, not whose. For those the record is
 * loaded and the people it concerns are compared against the session: bookings,
 * class registrations, packages, memberships and disputes, under every spelling
 * each of those ids appears as.
 *
 * <h2>What it still does not do</h2>
 * The long tail of single-endpoint ids — a note, a template, a grocery list —
 * is not covered here, and neither is any rule that depends on more than
 * identity (an admin-only action still needs a route rule; resolving a dispute
 * is one). This is a floor, not a ceiling.
 */
@Component
@RequiredArgsConstructor
public class OwnershipGuard implements HandlerInterceptor {

    /**
     * Coach sub-resources any signed-in user may read.
     *
     * <p>An allowlist, not a deny-list: something new and sensitive appearing
     * under {@code /api/coaches/{id}/…} is private by default, which is the
     * failure direction to prefer. The empty string is the profile itself.
     */
    private static final Set<String> PUBLIC_COACH_READS = Set.of(
            "", "packages", "ratings", "package-ratings", "pricing", "classes",
            "working-hours", "availability", "session-types", "certifications");

    /** The same for gyms — what a client needs in order to choose one. */
    private static final Set<String> PUBLIC_GYM_READS = Set.of(
            "", "classes", "coaches", "membership-tiers", "ratings", "pricing",
            "positions", "coach-packages");

    // Every spelling in use. Verified against the whole controller surface
    // rather than guessed — see the note on checkAny.
    private static final Set<String> BOOKING_IDS = Set.of("bookingId");
    private static final Set<String> CLASS_REGISTRATION_IDS =
            Set.of("classRegistrationId", "registrationId", "classRegId");
    private static final Set<String> PACKAGE_IDS = Set.of("clientPackageId");
    private static final Set<String> MEMBERSHIP_IDS = Set.of("clientMembershipId", "membershipId");
    private static final Set<String> DISPUTE_IDS = Set.of("disputeId");

    private final ClientProfileRepository clientProfileRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;
    private final AccessLinkRepository accessLinkRepository;

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser me)) {
            // Not this class's decision — either the rules already refused, or
            // the endpoint is deliberately public.
            return true;
        }
        if (me.isAdmin()) return true;

        Map<String, String> vars = (Map<String, String>) request.getAttribute(
                HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars == null || vars.isEmpty()) return true;

        boolean read = "GET".equalsIgnoreCase(request.getMethod());
        String path = request.getRequestURI();

        boolean allowed =
                   check(vars, "userId", id -> me.userId() != null && me.userId() == id)
                && check(vars, "clientProfileId", id -> mayReachClient(me, id))
                && check(vars, "coachProfileId", id ->
                        (read && isPublicRead(path, "coaches", PUBLIC_COACH_READS))
                        || ownsCoachProfile(me, id))
                && check(vars, "gymId", id ->
                        (read && isPublicRead(path, "gyms", PUBLIC_GYM_READS))
                        || managesGym(me, id))
                && checkAny(vars, BOOKING_IDS, id ->
                        accessLinkRepository.bookingVisibleTo(id, me.userId()) > 0)
                && checkAny(vars, CLASS_REGISTRATION_IDS, id ->
                        accessLinkRepository.classRegistrationVisibleTo(id, me.userId()) > 0)
                && checkAny(vars, PACKAGE_IDS, id ->
                        accessLinkRepository.clientPackageVisibleTo(id, me.userId()) > 0)
                && checkAny(vars, MEMBERSHIP_IDS, id ->
                        accessLinkRepository.clientMembershipVisibleTo(id, me.userId()) > 0)
                && checkAny(vars, DISPUTE_IDS, id ->
                        accessLinkRepository.disputeVisibleTo(id, me.userId()) > 0);

        if (!allowed) {
            // 404, not 403. "That exists but is not yours" confirms the id is
            // real, which is precisely what someone walking through numbers is
            // trying to learn.
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return false;
        }
        return true;
    }

    /**
     * Whether the segment straight after {@code /api/{collection}/{id}} is on
     * the allowlist.
     *
     * <p>Matching the one segment rather than the whole tail is deliberate:
     * {@code /api/coaches/7/packages} is browsable, and this must not
     * accidentally extend that to something like
     * {@code /api/coaches/7/packages/clients} that happens to share a prefix.
     */
    private boolean isPublicRead(String path, String collection, Set<String> allowed) {
        String marker = "/api/" + collection + "/";
        int start = path.indexOf(marker);
        if (start < 0) return false;
        String tail = path.substring(start + marker.length());
        int idEnd = tail.indexOf('/');
        if (idEnd < 0) return allowed.contains("");
        String next = tail.substring(idEnd + 1);
        int segEnd = next.indexOf('/');
        return allowed.contains(segEnd < 0 ? next : next.substring(0, segEnd));
    }

    /**
     * Whichever of these appears, run the check.
     *
     * <p>The same resource is spelled several ways across the codebase — a class
     * registration is {@code classRegistrationId} in one controller,
     * {@code registrationId} in another and {@code classRegId} in a third. A
     * guard keyed on one spelling would silently protect a third of the
     * endpoints and leave the rest open, which is a worse failure than not
     * guarding at all because it looks finished.
     */
    private boolean checkAny(Map<String, String> vars, Set<String> names, LongPredicate test) {
        for (String name : names) {
            if (!check(vars, name, test)) return false;
        }
        return true;
    }

    /** Absent variable passes; present-and-unparseable fails closed. */
    private boolean check(Map<String, String> vars, String name, LongPredicate test) {
        String raw = vars.get(name);
        if (raw == null) return true;
        try {
            return test.test(Long.parseLong(raw));
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * The client themselves, or a provider who actually serves them.
     *
     * <p>Short-circuited so the common case — a client reading their own data —
     * costs one lookup, and a provider's costs at most a handful. The
     * relationship queries run in the order they are most likely to hit.
     */
    private boolean mayReachClient(AuthenticatedUser me, long clientProfileId) {
        boolean owner = clientProfileRepository.findById(clientProfileId)
                .map(p -> p.getUser().getId().equals(me.userId()))
                .orElse(false);
        if (owner) return true;

        if (me.role() == UserRole.COACH) {
            return accessLinkRepository.bookingsBetween(me.userId(), clientProfileId) > 0
                || accessLinkRepository.packagesBetween(me.userId(), clientProfileId) > 0;
        }
        if (me.role() == UserRole.GYM_MANAGER) {
            return accessLinkRepository.membershipsAtGym(me.userId(), clientProfileId) > 0
                || accessLinkRepository.classRegistrationsAtGym(me.userId(), clientProfileId) > 0
                || accessLinkRepository.bookingsAtGym(me.userId(), clientProfileId) > 0;
        }
        // Another client. Never.
        return false;
    }

    private boolean ownsCoachProfile(AuthenticatedUser me, long coachProfileId) {
        return coachProfileRepository.findById(coachProfileId)
                .map(p -> p.getUser().getId().equals(me.userId()))
                .orElse(false);
    }

    private boolean managesGym(AuthenticatedUser me, long gymId) {
        return gymRepository.findById(gymId)
                .map(g -> g.getManager() != null && g.getManager().getId().equals(me.userId()))
                .orElse(false);
    }
}
