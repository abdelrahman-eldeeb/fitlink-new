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
 *       every write) belongs to the owner. With one exception, itself an
 *       allowlist: a coach's <em>employing</em> gym operates the routes it
 *       actually runs — see {@link #AFFILIATED_GYM_COACH_ROUTES}.</li>
 *   <li><b>Client data is reachable by the providers who serve that client,
 *       and no others.</b> Not by role — by relationship. A coach with a
 *       completed session or a package for this client gets in; the same coach gets nothing
 *       for a stranger. Role alone would mean one compromised coach account
 *       reads every client in the system. One relationship reads without
 *       writing: a place in a class the coach teaches, until the class
 *       ends — see {@link #reachableClients}.</li>
 * </ol>
 *
 * <h2>Resource ids, not just owner ids</h2>
 * Some paths name a record without saying whose it is —
 * {@code /api/bookings/847} is which booking, not whose. For those the record is
 * loaded and the people it concerns are compared against the session: bookings,
 * class registrations, packages, memberships and disputes, under every spelling
 * each of those ids appears as.
 *
 * <h2>Two kinds of check, and why they are not the same</h2>
 * Most of these ask whether the caller may <em>see</em> the record. A handful
 * ask something stricter, because their endpoint carries no owner id at all:
 * {@code /api/invitations/{id}/respond} names nobody, so this guard is the only
 * authorisation it will ever get, and letting through everyone who can see the
 * invitation would let the gym answer on the coach's behalf. Those checks are
 * named {@code …By} in {@link AccessLinkRepository} and admit one party.
 *
 * <h2>An owner id in the path is not the same as the record being theirs</h2>
 * {@code /api/clients/{clientProfileId}/diet/plans/{planId}} pins the client to
 * the session — and then happily accepts any {@code planId} in the world beside
 * it. The nested ids are therefore checked on their own account, not inherited
 * from the segment above them.
 *
 * <h2>What it still does not do</h2>
 * Nothing here reads a request body, so an endpoint that takes the owner as a
 * field rather than a path segment is outside this guard entirely. Neither is
 * any rule that depends on more than identity — an admin-only action still
 * needs a route rule; resolving a dispute is one. This is a floor, not a
 * ceiling.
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
            "working-hours", "availability", "session-types", "certifications",
            // Shown on the profile a client is deciding from, and every photo
            // in it was published with the client's consent confirmed. Only
            // ever a read — isPublicRead is gated on the method, so adding and
            // deleting are still the coach's alone.
            "portfolio");

    /**
     * Coach sub-resources the coach's <em>employing gym</em> may operate.
     *
     * <p>A third thing, alongside "public to read" and "the coach's own": a gym
     * runs the timetable its affiliated coaches work to, settles the cash their
     * clients hand over at the desk, and places packages on their behalf. The
     * code already said so in places — {@code bookingVisibleTo} admits the
     * manager because "the gym settles cash and assigns coaches for its
     * affiliated staff", and there is an endpoint whose whole purpose is a gym
     * creating a package for an affiliated coach — while
     * {@link #ownsCoachProfile} compared identities and answered 404 to all of
     * it. Six screens were dead on that disagreement.
     *
     * <p>An allowlist for the same reason as the one above: this is the coach's
     * data, and something new appearing under {@code /api/coaches/{id}/…} is
     * the coach's alone until someone decides otherwise. Earnings, templates,
     * plans, certifications and the profile itself are deliberately absent.
     */
    private static final Set<String> AFFILIATED_GYM_COACH_ROUTES = Set.of(
            "availability", "working-hours",
            "package-clients", "packages",
            // The roster itself, under /api/gyms/{gymId}/coaches/{id}/…: what the
            // coach keeps of a session price, and letting them go. Missing until
            // 2026-09-16, so Save Split and Remove answered an empty 404 (gym
            // click-through, HANDOFF §0.0).
            "session-share", "remove");

    /** The same for gyms — what a client needs in order to choose one. */
    private static final Set<String> PUBLIC_GYM_READS = Set.of(
            "", "classes", "coaches", "membership-tiers", "ratings", "pricing",
            "positions", "coach-packages", "tour");

    // Every spelling in use. Verified against the whole controller surface
    // rather than guessed — see the note on checkAny.
    private static final Set<String> BOOKING_IDS = Set.of("bookingId");
    private static final Set<String> CLASS_REGISTRATION_IDS =
            Set.of("classRegistrationId", "registrationId", "classRegId");
    private static final Set<String> PACKAGE_IDS = Set.of("clientPackageId");
    private static final Set<String> MEMBERSHIP_IDS = Set.of("clientMembershipId", "membershipId");
    private static final Set<String> DISPUTE_IDS = Set.of("disputeId");
    private static final Set<String> CONVERSATION_IDS = Set.of("conversationId");

    /**
     * The single-endpoint ids, checked by route rather than by name.
     *
     * <p>By name alone these are not decidable. {@code requestId} is a diet
     * request, a grocery request, a workout request <em>and</em> a reschedule
     * request; {@code slotId} is a coach's own calendar entry on one route and
     * a queue anyone may join on another. A rule keyed on the variable would
     * either lock legitimate callers out of half of them or wave the other half
     * through, and both failures look identical from here.
     *
     * <p>Admin-only ids are deliberately absent: {@code issueId},
     * {@code appealId}, {@code noteId} and the rest live under
     * {@code /api/admin/**}, which the route rules already close, and an admin
     * has returned from this method long before reaching them.
     */
    private static final Set<String> LONG_TAIL_IDS = Set.of(
            "classScheduleId", "positionId", "packageId", "membershipTierId",
            "applicationId", "invitationId", "inquiryId", "decisionId",
            "slotId", "notificationId", "planId", "listId", "itemId",
            "requestId", "templateId", "areaId", "linkId", "certId",
            "photoId", "chargeId", "healthMetricId", "entryId", "perkId", "runId");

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
                && check(vars, "clientProfileId", id -> isSharedHealthRead(path)
                        // My Health has its own, narrower rule — never the
                        // general one, which a single completed session meets.
                        ? read && mayReadSharedHealth(me, id)
                        : (read ? mayReachClient(me, id) : mayWriteClient(me, id))
                        || (read && isProspectRead(path) && mayBrowseProspect(me, id))
                        || staffMarksAttendance(me, vars, path, request.getMethod()))
                && check(vars, "coachProfileId", id ->
                        (read && isPublicRead(path, "coaches", PUBLIC_COACH_READS))
                        || ownsCoachProfile(me, id)
                        || affiliatedGymOperates(me, id, path))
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
                        accessLinkRepository.disputeVisibleTo(id, me.userId()) > 0)
                && checkAny(vars, CONVERSATION_IDS, id ->
                        accessLinkRepository.conversationVisibleTo(id, me.userId()) > 0)

                && checkLongTail(vars, path, request.getMethod(), me);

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
     * Runs whichever long-tail ids this request actually carries.
     *
     * <p>Separate from the chain above because these are matched on the route,
     * not the variable, and threading a path through fourteen lambdas would
     * bury the one thing worth reading: which route each rule belongs to.
     */
    private boolean checkLongTail(Map<String, String> vars, String path,
                                  String method, AuthenticatedUser me) {
        for (String name : LONG_TAIL_IDS) {
            String raw = vars.get(name);
            if (raw == null) continue;
            long id;
            try {
                id = Long.parseLong(raw);
            } catch (NumberFormatException e) {
                return false;
            }
            if (!longTailAllowed(name, id, path, method, me)) return false;
        }
        return true;
    }

    /**
     * One id, on one route.
     *
     * <p>Every branch ends in {@code false}: an id on a route not listed here
     * is refused rather than allowed. That is the whole point of matching by
     * route — a new endpoint that reuses one of these spellings is closed until
     * somebody adds it, instead of inheriting a rule written for a different
     * resource. The cost is a 404 on a forgotten route, which shows up the
     * first time it is called; the alternative costs a silent hole that shows
     * up never.
     */
    private boolean longTailAllowed(String name, long id, String path,
                                    String method, AuthenticatedUser me) {
        Long userId = me.userId();
        boolean post = "POST".equalsIgnoreCase(method);
        boolean get  = "GET".equalsIgnoreCase(method);
        switch (name) {
            case "classScheduleId": {
                // Joining a class's waiting list, like taking a place in it,
                // has to work before any relationship to the class exists.
                if (post && path.startsWith("/api/waitlist/classes/")) return true;
                String segment = segmentAfterId(path, "classes");
                if (segment != null) {
                    // Browsing a class, and taking a place in one, are open.
                    if (get && segment.isEmpty()) return true;
                    if (post && "registrations".equals(segment)) return true;
                    // Capacity and the roster are the gym's, not a registrant's:
                    // being in a class does not entitle you to resize it or to
                    // read everyone else's name off it.
                    if ("slots".equals(segment) || (get && "registrations".equals(segment)))
                        return accessLinkRepository.classScheduleStaffedBy(id, userId) > 0;
                    // Cancelling a place and confirming attendance: the client
                    // does both, and the clientProfileId beside them is already
                    // pinned to the session by the rule above.
                    return accessLinkRepository.classScheduleVisibleTo(id, userId) > 0;
                }
                // /api/gyms/{gymId}/classes/{id}/… — reached only with a gym id
                // that has already been pinned, so visibility is enough here.
                return under(path, "/classes/")
                    && accessLinkRepository.classScheduleVisibleTo(id, userId) > 0;
            }

            case "slotId":
                if (post && path.startsWith("/api/waitlist/slots/")) return true;
                return path.contains("/availability/")
                    && accessLinkRepository.availabilitySlotOwnedBy(id, userId) > 0;

            case "positionId":
                // Applying to a vacancy is open to any coach, for the same
                // reason: the applicant has no tie to the position until then.
                if (post && "applications".equals(segmentAfterId(path, "positions"))) return true;
                return under(path, "/api/positions/")
                    && accessLinkRepository.gymPositionOwnedBy(id, userId) > 0;

            case "packageId":
                return under(path, "/api/packages/")
                    && accessLinkRepository.coachPackageOwnedBy(id, userId) > 0;
            case "membershipTierId":
                return under(path, "/api/membership-tiers/")
                    && accessLinkRepository.membershipTierOwnedBy(id, userId) > 0;
            case "applicationId":
                return under(path, "/api/applications/")
                    && accessLinkRepository.applicationReviewableBy(id, userId) > 0;
            case "invitationId":
                return under(path, "/api/invitations/")
                    && accessLinkRepository.invitationAnswerableBy(id, userId) > 0;
            case "inquiryId":
                return under(path, "/api/inquiries/")
                    && accessLinkRepository.inquiryAnswerableBy(id, userId) > 0;
            case "decisionId":
                return under(path, "/api/package-cancellations/")
                    && accessLinkRepository.packageCancellationDecidableBy(id, userId) > 0;
            case "notificationId":
                return path.contains("/notifications/")
                    && accessLinkRepository.notificationOwnedBy(id, userId) > 0;
            case "planId":
                return path.contains("/diet/plans/")
                    && accessLinkRepository.dietPlanVisibleTo(id, userId) > 0;
            case "listId":
                return path.contains("/grocery/lists/")
                    && accessLinkRepository.groceryListVisibleTo(id, userId) > 0;
            case "itemId":
                return path.contains("/items/")
                    && accessLinkRepository.groceryItemVisibleTo(id, userId) > 0;
            // areaId / linkId: the 360° tour is written only under
            // /api/admin/gyms/{gymId}/tour (phase_cb), which only admin reaches;
            // anyone else falls to the default and is refused.
            case "certId":
                return path.contains("/certifications/")
                    && accessLinkRepository.certificationOwnedBy(id, userId) > 0;
            case "photoId":
                return path.contains("/portfolio/")
                    && accessLinkRepository.portfolioPhotoOwnedBy(id, userId) > 0;
            case "chargeId":
                return under(path, "/api/penalty-charges/")
                    && accessLinkRepository.penaltyChargeVisibleTo(id, userId) > 0;
            case "entryId":
                return under(path, "/api/waitlist/")
                    && accessLinkRepository.waitlistEntryOwnedBy(id, userId) > 0;

            case "runId":
                // My Runs (phase_cf): the client's own runs only. RunService
                // also looks the run up with its owner; this is the floor.
                return under(path, "/api/fitness/runs/")
                    && accessLinkRepository.runOwnedBy(id, userId) > 0;

            case "perkId":
                // Redeeming a perk is any client's to do; editing the catalogue
                // is under /api/admin and never reaches this method.
                return under(path, "/api/loyalty-perks/");

            case "healthMetricId": {
                // Annotating a client's reading is client data reached by
                // relationship, so it goes through that rule rather than a
                // second copy of it — its write half for a write, so a class
                // the coach teaches reads the annotations but adds none.
                if (!under(path, "/api/health-metrics/")) return false;
                Long clientProfileId = accessLinkRepository.healthMetricClientId(id);
                return clientProfileId != null
                        && ((get ? mayReachClient(me, clientProfileId) : mayWriteClient(me, clientProfileId))
                            || (get && mayBrowseProspect(me, clientProfileId)));
            }

            case "requestId":
                if (path.contains("/diet/requests/"))
                    return accessLinkRepository.dietPlanRequestVisibleTo(id, userId) > 0;
                if (path.contains("/grocery/requests/"))
                    return accessLinkRepository.groceryListRequestVisibleTo(id, userId) > 0;
                if (path.contains("/workout-plan-requests/"))
                    return accessLinkRepository.workoutPlanRequestVisibleTo(id, userId) > 0;
                if (path.contains("/reschedule-requests/"))
                    return accessLinkRepository.rescheduleRequestVisibleTo(id, userId) > 0;
                return false;

            case "templateId":
                if (path.contains("/diet-templates/"))
                    return accessLinkRepository.dietTemplateOwnedBy(id, userId) > 0;
                if (path.contains("/grocery-templates/"))
                    return accessLinkRepository.groceryTemplateOwnedBy(id, userId) > 0;
                if (path.contains("/workout-templates/"))
                    return accessLinkRepository.workoutTemplateOwnedBy(id, userId) > 0;
                return false;

            default:
                return false;
        }
    }

    /** Whether the route is one this rule was written for. */
    private boolean under(String path, String marker) {
        return path.contains(marker);
    }

    /**
     * The one segment following {@code /api/{collection}/{id}}, or the empty
     * string when the id ends the path. Null when the collection is absent.
     */
    private String segmentAfterId(String path, String collection) {
        String marker = "/api/" + collection + "/";
        int start = path.indexOf(marker);
        if (start < 0) return null;
        String tail = path.substring(start + marker.length());
        int idEnd = tail.indexOf('/');
        if (idEnd < 0) return "";
        String next = tail.substring(idEnd + 1);
        int segEnd = next.indexOf('/');
        return segEnd < 0 ? next : next.substring(0, segEnd);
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
        String segment = segmentAfterId(path, collection);
        return segment != null && allowed.contains(segment);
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
     * The client themselves, or a provider who actually serves them — to read.
     *
     * <p>Public because a response has to be able to say whether its client
     * link will open ({@link ClientContact}) — the rule is this one, not a copy.
     */
    public boolean mayReachClient(AuthenticatedUser me, long clientProfileId) {
        return reachableClients(me, java.util.List.of(clientProfileId)).contains(clientProfileId);
    }

    /**
     * The same, to write: every relationship but the read-only one, a class
     * the coach teaches (owner, 2026-09-19). Every non-GET that names a client
     * comes through here, so a write added later is covered the day it exists.
     */
    public boolean mayWriteClient(AuthenticatedUser me, long clientProfileId) {
        return reach(me, java.util.List.of(clientProfileId), false).contains(clientProfileId);
    }

    /**
     * Which of these clients {@code me} may reach — {@link #mayReachClient} for
     * a whole page of rows, at a fixed number of queries however long the page.
     *
     * <ul>
     *   <li><b>Client:</b> themselves only.</li>
     *   <li><b>Coach:</b> a session they have run (COMPLETED), or a package
     *       bought from them that was not turned down or refunded in full —
     *       both to read and to write. And, <em>read-only</em>, a place
     *       (REGISTERED or ATTENDED) in a class they teach now, until the class
     *       ends (owner, 2026-09-19): once class_date + end_time has passed it
     *       gives nothing, attended or not. Nothing else reached through their
     *       gym: its memberships, other classes and colleagues' sessions are
     *       the gym's, not theirs.</li>
     *   <li><b>Gym manager:</b> the same rule (owner, 2026-09-18) — a session
     *       with one of its coaches once COMPLETED, a class place once
     *       ATTENDED, a membership while it is a real purchase.</li>
     * </ul>
     * Something still to come shows the phone on that booking or roster row,
     * and nothing more; something cancelled counts for nothing.
     */
    public java.util.Set<Long> reachableClients(AuthenticatedUser me, java.util.Collection<Long> clientProfileIds) {
        return reach(me, clientProfileIds, true);
    }

    /**
     * @param toRead true includes the read-only relationship; a write leaves
     *               it out, and skips its query.
     */
    private java.util.Set<Long> reach(AuthenticatedUser me, java.util.Collection<Long> clientProfileIds,
                                      boolean toRead) {
        java.util.Set<Long> ids = new java.util.HashSet<>(clientProfileIds);
        ids.remove(null);
        java.util.Set<Long> reachable = new java.util.HashSet<>();
        if (ids.isEmpty()) return reachable;
        if (me.isAdmin()) return ids;

        if (me.role() == UserRole.CLIENT) {
            clientProfileRepository.findByUserId(me.userId())
                    .map(p -> p.getId())
                    .filter(ids::contains)
                    .ifPresent(reachable::add);
            return reachable;
        }
        if (me.role() == UserRole.COACH) {
            // A session counts once it has been run, not when it is booked
            // (FL-17, owner 2026-09-18): otherwise booking and cancelling at
            // once opened the client's record to that coach for good. The
            // upcoming session's own needs — the booking, its plan, its note,
            // the client's injury notes — are reached by bookingId instead.
            reachable.addAll(accessLinkRepository.clientsWithCompletedBookings(me.userId(), ids));
            reachable.addAll(accessLinkRepository.clientsWithPackages(me.userId(), ids));
            if (toRead) {
                // The deployment's own clock and zone (Africa/Cairo, pinned by
                // ProductionSafetyCheck) — the one class times are stored in.
                java.time.LocalDateTime now = java.time.LocalDateTime.now();
                reachable.addAll(accessLinkRepository.clientsInClassesTaught(
                        me.userId(), ids, now.toLocalDate(), now.toLocalTime()));
            }
            return reachable;
        }
        if (me.role() == UserRole.GYM_MANAGER) {
            reachable.addAll(accessLinkRepository.clientsWithMembershipsAtGym(me.userId(), ids));
            reachable.addAll(accessLinkRepository.clientsWithCompletedBookingsAtGym(me.userId(), ids));
            reachable.addAll(accessLinkRepository.clientsWithAttendedClassesAtGym(me.userId(), ids));
        }
        // Another role reaches no client. Never.
        return reachable;
    }

    /**
     * Whether this coach may read this client's My Health — the data a
     * connected wearable (WHOOP) recorded about their body (phase_cg, owner
     * 2026-10-08). Narrower than {@link #mayReachClient}, deliberately:
     * <ul>
     *   <li>an <b>individual session</b> counts only while it is still ahead —
     *       CONFIRMED, paid, its end not yet passed. It ends when the session
     *       ends; a completed, cancelled or no-show session gives nothing;</li>
     *   <li>a <b>package</b> counts while it is live: paid, this coach is its
     *       coach now, not ended, sessions left, not refunded in full (the
     *       liveness {@code PackageMessagingService.closedReason} uses). A
     *       package session's booking also counts as a session.</li>
     * </ul>
     * Coaches only; nobody else reaches another person's My Health. This is
     * the relationship half — the client's own "share with my coaches" switch
     * is checked after it, by {@code MyHealthService}.
     */
    public boolean mayReadSharedHealth(AuthenticatedUser me, long clientProfileId) {
        if (me.role() != UserRole.COACH) return false;
        java.util.List<Long> ids = java.util.List.of(clientProfileId);
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        return !accessLinkRepository.clientsWithUpcomingSessions(me.userId(), ids, now).isEmpty()
                || !accessLinkRepository.clientsWithLivePackages(me.userId(), ids, now).isEmpty();
    }

    private static final java.util.regex.Pattern SHARED_HEALTH_READS = java.util.regex.Pattern.compile(
            "^/api/clients/\\d+/health/wearable/?$");

    private static boolean isSharedHealthRead(String path) {
        return SHARED_HEALTH_READS.matcher(path).matches();
    }

    /**
     * What a coach may read about a client they have not worked with yet
     * (owner decision 2026-09-18): the profile — previous trainers and gyms —
     * health notes and progress, so a coach can decide whether to introduce
     * themselves. Reads only, these paths only, and the phone number stays
     * locked in the response until the client buys (UserServiceImpl).
     */
    private static final java.util.regex.Pattern PROSPECT_READS = java.util.regex.Pattern.compile(
            "^/api/clients/\\d+(/health/(notes|metrics))?/?$");

    private static boolean isProspectRead(String path) {
        return PROSPECT_READS.matcher(path).matches();
    }

    /**
     * An approved coach, looking at a client who is open to coach inquiries —
     * the existing "let coaches introduce themselves" setting. New clients
     * start with it off (owner, 2026-09-18; phase_au), and a client who has it
     * off is reachable only through a completed session or a package.
     */
    private boolean mayBrowseProspect(AuthenticatedUser me, long clientProfileId) {
        if (me.role() != UserRole.COACH) return false;
        boolean approvedCoach = coachProfileRepository.findByUserId(me.userId())
                .map(c -> c.getApprovalStatus() == com.example.fitlink.common.model.ApprovalStatus.APPROVED)
                .orElse(false);
        if (!approvedCoach) return false;
        return clientProfileRepository.findById(clientProfileId)
                .map(c -> !Boolean.TRUE.equals(c.getBlockCoachInquiries()))
                .orElse(false);
    }

    private static final java.util.regex.Pattern CLASS_ATTEND =
            java.util.regex.Pattern.compile("^/api/classes/\\d+/registrations/\\d+/attend/?$");

    /**
     * The class's own staff marking a place attended: the gym running it, or
     * the coach teaching it now (owner, 2026-09-19). Scoped to the class, not
     * to the client — it lets this one route through and widens nothing in
     * {@link #mayWriteClient}. Whether the client holds a place in the class,
     * and the coach's time window, are the service's to say.
     */
    private boolean staffMarksAttendance(AuthenticatedUser me, Map<String, String> vars,
                                         String path, String method) {
        if (!"PATCH".equalsIgnoreCase(method) || !CLASS_ATTEND.matcher(path).matches()) return false;
        if (me.role() != UserRole.COACH && me.role() != UserRole.GYM_MANAGER) return false;
        try {
            long classScheduleId = Long.parseLong(vars.get("classScheduleId"));
            return accessLinkRepository.classScheduleStaffedBy(classScheduleId, me.userId()) > 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private boolean ownsCoachProfile(AuthenticatedUser me, long coachProfileId) {
        return coachProfileRepository.findById(coachProfileId)
                .map(p -> p.getUser().getId().equals(me.userId()))
                .orElse(false);
    }

    /**
     * Whether this is the coach's gym, acting on a route that is the gym's to
     * act on.
     *
     * <p>Both halves are load-bearing. Without the route test this would hand
     * a gym every endpoint under an affiliated coach, earnings included;
     * without the affiliation test it would hand every gym every coach. The
     * database is only asked once the route has already said yes, so the
     * ordinary case — a coach reading their own data — costs nothing.
     */
    private boolean affiliatedGymOperates(AuthenticatedUser me, long coachProfileId, String path) {
        if (me.role() != UserRole.GYM_MANAGER) return false;
        if (!gymOperableCoachRoute(path)) return false;
        return accessLinkRepository.coachAffiliatedWithManager(coachProfileId, me.userId()) > 0;
    }

    private boolean gymOperableCoachRoute(String path) {
        // The gym's view of one coach's diary. Named /coach/{id} rather than
        // sitting under /api/coaches, so the segment rule below cannot see it.
        if (path.startsWith("/api/bookings/coach/")) return true;
        String segment = segmentAfterCoachId(path);
        return segment != null && AFFILIATED_GYM_COACH_ROUTES.contains(segment);
    }

    /**
     * The segment after {@code …/coaches/{id}}, wherever that pair appears.
     *
     * <p>Deliberately not {@link #segmentAfterId}, which anchors on
     * {@code /api/coaches/}: a gym reaches one of these through
     * {@code /api/gyms/{gymId}/coaches/{coachProfileId}/packages}, and
     * anchoring would miss it. Kept separate rather than loosening that method,
     * because widening what counts as a public coach read is not the same
     * decision as widening what counts as the gym's route.
     */
    private String segmentAfterCoachId(String path) {
        int start = path.indexOf("/coaches/");
        if (start < 0) return null;
        String tail = path.substring(start + "/coaches/".length());
        int idEnd = tail.indexOf('/');
        if (idEnd < 0) return "";
        String next = tail.substring(idEnd + 1);
        int segEnd = next.indexOf('/');
        return segEnd < 0 ? next : next.substring(0, segEnd);
    }

    private boolean managesGym(AuthenticatedUser me, long gymId) {
        return gymRepository.findById(gymId)
                .map(g -> g.getManager() != null && g.getManager().getId().equals(me.userId()))
                .orElse(false);
    }
}
