package com.example.fitlink.auth.web;

import com.example.fitlink.user.model.UserRole;
import org.springframework.util.AntPathMatcher;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Which <em>kinds</em> of account may call each endpoint.
 *
 * <h2>Why this exists next to OwnershipGuard rather than inside it</h2>
 * {@link OwnershipGuard} answers "is this record yours?". It says so itself:
 * <em>an admin-only action still needs a route rule; this is a floor, not a
 * ceiling.</em> That floor is load-bearing and stays exactly as it is. What it
 * cannot answer is "should an account of your kind ever be able to call this at
 * all?", because a great many endpoints name no owner for it to pin.
 *
 * <p>{@code GET /api/clients/search} is the cleanest example. It browses every
 * client in the system by name and gender, it has no id in the path, and so
 * OwnershipGuard has nothing to check — every signed-in account could read the
 * client directory, including other clients. No ownership rule fixes that; only
 * a statement that this endpoint is for coaches and gyms does.
 *
 * <h2>The two layers compose, and neither subsumes the other</h2>
 * Role says which kinds of actor may ever reach an endpoint; ownership says
 * which records they then get. Client data stays reachable by the providers who
 * serve that client — the rules below admit COACH and GYM_MANAGER to client
 * reads on purpose, and OwnershipGuard still requires the booking or package
 * that makes the relationship real. Tightening role here would break coaches;
 * loosening ownership there would expose strangers. Both, or neither.
 *
 * <h2>Failing closed</h2>
 * {@link #rolesFor} returns empty when nothing matches, and {@link RoleGuard}
 * treats that as a refusal. A new endpoint on a path family below inherits that
 * family's conservative default — a new {@code /api/coaches/…} write is
 * coach-only until someone says otherwise — and a new endpoint outside every
 * family is denied to everybody until a rule is written for it. Forgetting to
 * think about authorisation therefore produces a 403 in development, not a hole
 * in production.
 *
 * <h2>Order matters</h2>
 * First match wins, so specific patterns precede the family defaults they sit
 * inside. ADMIN is absent throughout: administrators short-circuit in
 * {@link RoleGuard} exactly as they do in OwnershipGuard, and repeating them on
 * every line would only be a chance to omit one.
 */
public final class RolePolicy {

    private RolePolicy() {}

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private static final Set<UserRole> CLIENT = Set.of(UserRole.CLIENT);
    private static final Set<UserRole> COACH = Set.of(UserRole.COACH);
    private static final Set<UserRole> GYM = Set.of(UserRole.GYM_MANAGER);
    private static final Set<UserRole> COACH_OR_GYM = Set.of(UserRole.COACH, UserRole.GYM_MANAGER);
    private static final Set<UserRole> CLIENT_OR_COACH = Set.of(UserRole.CLIENT, UserRole.COACH);
    /** Any signed-in account. Spelled out so "everyone" is a decision, not a gap. */
    private static final Set<UserRole> ANY =
            Set.of(UserRole.CLIENT, UserRole.COACH, UserRole.GYM_MANAGER);

    /** {@code methods} empty means every verb. */
    public record Rule(Set<String> methods, String pattern, Set<UserRole> roles) {}

    private static Rule rule(String spec, Set<UserRole> roles) {
        String[] parts = spec.split(" ", 2);
        if (parts.length == 1) return new Rule(Set.of(), parts[0], roles);
        Set<String> verbs = Set.of(parts[0].split(","));
        return new Rule(verbs, parts[1], roles);
    }

    /**
     * Administrators only. Empty means no non-admin role qualifies — an
     * explicit "nobody here" rather than a gap, since RoleGuard treats a
     * missing rule and a rule admitting nobody very differently in its log.
     */
    private static final Set<UserRole> ADMIN_ONLY = Set.of();

    private static final List<Rule> RULES = List.of(

            // ── the administrative surface ─────────────────────────────────
            // SecurityConfig already pins these by route and an admin has
            // short-circuited out of RoleGuard long before here. Stated anyway
            // so the table describes the whole surface and the coverage test
            // can prove it does.
            rule("/api/admin/**", ADMIN_ONLY),
            rule("/api/auth/admin/**", ADMIN_ONLY),
            rule("PATCH /api/disputes/*/resolve", ADMIN_ONLY),
            rule("GET /api/disputes/open", ADMIN_ONLY),

            // ── account and session ────────────────────────────────────────
            // Everything here is about the caller's own account, and every
            // role has one. OwnershipGuard pins userId to the session.
            rule("PUT /api/users/*/client-profile/fitness-goals", CLIENT),
            rule("POST /api/users/*/memberships/*/entry-pass", CLIENT),
            rule("POST /api/users/*/packages/*/pass", CLIENT),
            rule("GET /api/users/*/qr", CLIENT),
            rule("GET /api/users/*/qr/*/image", CLIENT),
            rule("/api/users/**", ANY),
            // The signed-in device's own live event stream (LiveEventHub):
            // every role gets notifications.
            rule("GET /api/events/stream", ANY),
            rule("/api/conversations", CLIENT_OR_COACH),
            rule("/api/conversations/**", CLIENT_OR_COACH),
            rule("/api/auth/**", ANY),

            // ── client-owned data ──────────────────────────────────────────
            // The directory search: no owner in the path, so ownership cannot
            // help. Coach-facing by design — see the class comment.
            rule("GET /api/clients/search", COACH_OR_GYM),
            // Writes belong to the client whose data it is. A coach writes
            // plans through /api/coaches/**, never through here.
            rule("POST /api/clients/*/diet/requests", CLIENT),
            rule("POST /api/clients/*/grocery/requests", CLIENT),
            rule("POST /api/clients/*/workout-plan-requests/**", CLIENT),
            rule("DELETE /api/clients/*/diet/requests/*", CLIENT),
            rule("DELETE /api/clients/*/grocery/requests/*", CLIENT),
            rule("DELETE /api/clients/*/workout-plan-requests/*", CLIENT),
            rule("PATCH /api/clients/*/diet/plans/*/complete", CLIENT),
            rule("PATCH /api/clients/*/grocery/lists/**", CLIENT),
            rule("POST /api/clients/*/health/**", CLIENT),
            rule("POST /api/clients/*/penalty/**", CLIENT),
            // A Token wallet is the client's alone (phase_bu): unlike the rest
            // of a client's data, not readable by the coaches who serve them.
            rule("/api/clients/*/tokens", CLIENT),
            rule("/api/clients/*/tokens/**", CLIENT),
            rule("PUT /api/clients/*/bookings/*/workout-log", CLIENT),
            // Reads stay open to the providers who serve this client;
            // OwnershipGuard requires the relationship that makes it theirs.
            // A client's My Health as their coach sees it (phase_cg). Coaches
            // only — not the gym, not another client. Which coach is
            // OwnershipGuard's call (mayReadSharedHealth), then the sharing
            // switch is MyHealthService's.
            rule("GET /api/clients/*/health/wearable", Set.of(UserRole.COACH)),
            rule("GET /api/clients/**", ANY),
            rule("/api/clients/**", CLIENT),

            // ── coach-owned data ───────────────────────────────────────────
            // An inquiry is a coach approaching a prospective client — the
            // entity says so ("mirrors GymInvitation, but coach → client"), and
            // the path names the coach sending it, whom OwnershipGuard pins.
            // CLIENT here made the endpoint unreachable by anybody: the client
            // it admitted was then refused by ownsCoachProfile.
            rule("POST /api/coaches/*/inquiries", COACH),
            // Browsing coaches is how a client picks one.
            rule("GET /api/coaches/search", ANY),
            rule("GET /api/coaches/recommended", CLIENT),
            rule("GET /api/coaches/user/*", ANY),
            // The browsable subset, mirroring OwnershipGuard.PUBLIC_COACH_READS.
            rule("GET /api/coaches/*", ANY),
            rule("GET /api/coaches/*/packages", ANY),
            rule("GET /api/coaches/*/ratings", ANY),
            rule("GET /api/coaches/*/package-ratings", ANY),
            rule("GET /api/coaches/*/pricing", ANY),
            rule("GET /api/coaches/*/classes", ANY),
            rule("GET /api/coaches/*/working-hours", ANY),
            rule("GET /api/coaches/*/availability", ANY),
            // US-43a — the same list including already-taken slots, so a client
            // can join the waitlist for one. Client-facing, and it needs its own
            // rule: the pattern above matches one segment, so without this the
            // "/**" catch-all below claimed it for COACH and the client's
            // "Book a Session" panel answered 403 for everybody. Found by
            // driving the screen (§6p).
            rule("GET /api/coaches/*/availability/all", ANY),
            rule("GET /api/coaches/*/session-types", ANY),
            rule("GET /api/coaches/*/certifications", ANY),
            // The coach's own before/after photos, shown on the profile a
            // client is deciding from. Reads only — adding and deleting stay
            // with the coach, under the catch-all below. Also found by driving
            // the screen (§6p).
            rule("GET /api/coaches/*/portfolio", ANY),
            // The routes a coach's employing gym runs: it owns the timetable
            // they work to and sells packages on their behalf. Scoped twice over —
            // OwnershipGuard.affiliatedGymOperates admits only *this* coach's
            // gym, and only on these same routes, so a rule here is a
            // statement about the kind of actor and never about which one.
            rule("PATCH,DELETE /api/coaches/*/availability/*", COACH_OR_GYM),
            rule("PUT /api/coaches/*/working-hours", COACH_OR_GYM),
            rule("GET /api/coaches/*/package-clients", COACH_OR_GYM),
            // Everything else under a coach — earnings, pending payments,
            // templates, every write — is that coach's own.
            rule("/api/coaches/**", COACH),

            // ── gym-owned data ─────────────────────────────────────────────
            rule("GET /api/gyms/search", ANY),
            // Also public (SecurityConfig.PUBLIC_READS) for signed-out coach
            // sign-up; this rule is what a signed-in caller is checked against.
            rule("GET /api/gyms/directory", ANY),
            rule("GET /api/gyms/manager/*", GYM),
            rule("GET /api/gyms/*", ANY),
            rule("GET /api/gyms/*/classes", ANY),
            rule("GET /api/gyms/*/classes/completed", GYM),
            rule("GET /api/gyms/*/coaches", ANY),
            rule("GET /api/gyms/*/membership-tiers", ANY),
            rule("GET /api/gyms/*/ratings", ANY),
            rule("GET /api/gyms/*/pricing", ANY),
            rule("GET /api/gyms/*/positions", ANY),
            rule("GET /api/gyms/*/coach-packages", ANY),
            // Published tours for everyone; the service shows a draft only
            // to admin and the gym's own manager. Writing is /api/admin/**.
            rule("GET /api/gyms/*/tour", ANY),
            rule("/api/gyms/**", GYM),

            // ── bookings ───────────────────────────────────────────────────
            // Booking is a client action; the coach side is coach-cancel,
            // complete and the session note.
            rule("POST /api/bookings", CLIENT),
            rule("GET /api/bookings/client/*", CLIENT_OR_COACH),
            // The gym reads an affiliated coach's diary from its Coaches tab;
            // the path carries a coachProfileId, so ownership still scopes it.
            rule("GET /api/bookings/coach/*", COACH_OR_GYM),
            rule("GET /api/bookings/gym/*/pending-assignments", GYM),
            rule("PATCH /api/bookings/*/coach-cancel", COACH),
            rule("PATCH /api/bookings/*/complete", COACH),
            rule("PUT /api/bookings/*/session-note", COACH),
            rule("GET /api/bookings/*/session-note", COACH),
            // The plan editor's injury warning for an upcoming session (FL-17);
            // the controller narrows it to that booking's own coach.
            rule("GET /api/bookings/*/health-notes", COACH),
            rule("GET /api/bookings/*/workout-plan", CLIENT_OR_COACH),
            rule("GET /api/bookings/*/workout-log", CLIENT_OR_COACH),
            rule("PATCH /api/bookings/*/cancel", CLIENT),
            rule("POST /api/bookings/*/rating", CLIENT),
            // Either party proposes and the other approves — the shared
            // RescheduleWidget is rendered on both MyBookings screens, and
            // AccessLinkRepository.rescheduleRequestVisibleTo says the same:
            // "a reschedule can be proposed by either and is approved by the
            // other". CLIENT here made a coach's proposal a 403. The GET below
            // already had both, which is what gave the mistake away.
            rule("POST /api/bookings/*/reschedule-requests", CLIENT_OR_COACH),
            rule("GET /api/bookings/*/reschedule-requests", CLIENT_OR_COACH),
            rule("PATCH /api/bookings/*/calendar-event", CLIENT_OR_COACH),
            // The gym's "pending assignments" screen confirms the proposed
            // coach or picks a different one, from the same button — and
            // reassign-coach one line below is already GYM. bookingVisibleTo
            // admits the affiliated gym for exactly this reason: "the gym
            // settles cash and assigns coaches for its affiliated staff".
            rule("PATCH /api/bookings/*/confirm-assignment", COACH_OR_GYM),
            rule("PATCH /api/bookings/*/reassign-coach", GYM),
            // Cash was handed to whoever ran the session.
            rule("PATCH /api/bookings/*/payment/**", COACH_OR_GYM),
            rule("GET /api/bookings/*", ANY),
            rule("/api/bookings/**", CLIENT),

            // ── classes and registrations ──────────────────────────────────
            rule("GET /api/classes", ANY),
            rule("GET /api/classes/*", ANY),
            rule("POST /api/classes/*/registrations", CLIENT),
            rule("GET /api/classes/*/registrations", COACH_OR_GYM),
            rule("DELETE /api/classes/*/registrations/*", CLIENT),
            // US-13b: the client confirms they attended, which is what
            // unlocks rating the gym — the controller says so, and
            // OwnershipGuard pins the clientProfileId beside it to the
            // session. Staff mark the roster through the same endpoint, so
            // all three belong here; COACH_OR_GYM alone made a client's
            // rating flow fail at the attendance step that precedes it.
            rule("PATCH /api/classes/*/registrations/*/attend", ANY),
            rule("PATCH /api/classes/*/slots", COACH_OR_GYM),
            rule("POST /api/class-registrations/*/rating", CLIENT),
            rule("POST /api/class-registrations/*/dispute", CLIENT),
            rule("GET /api/class-registrations/*/dispute", CLIENT),
            rule("PATCH /api/class-registrations/*/payment/**", COACH_OR_GYM),
            rule("/api/classes/**", COACH_OR_GYM),
            rule("/api/class-registrations/**", CLIENT),

            // ── packages and memberships ───────────────────────────────────
            rule("POST /api/client-packages/purchase", CLIENT),
            // Package messaging (phase_bv): the package's client and its coach.
            // Which of the two the caller is — or neither, a 404 — is the
            // service's call; OwnershipGuard pins the package / conversation.
            rule("POST /api/client-packages/*/conversation", CLIENT_OR_COACH),
            rule("POST /api/client-packages/*/rating", CLIENT),
            rule("POST /api/client-packages/*/dispute", CLIENT),
            rule("GET /api/client-packages/*/dispute", CLIENT),
            rule("PATCH /api/client-packages/*/payment/**", COACH_OR_GYM),
            rule("PATCH /api/client-packages/*/assign-coach", GYM),
            rule("POST /api/client-memberships/purchase", CLIENT),
            rule("POST /api/client-memberships/*/rating", CLIENT),
            rule("POST /api/client-memberships/*/dispute", CLIENT),
            rule("GET /api/client-memberships/*/dispute", CLIENT),
            rule("PATCH /api/client-memberships/*/payment/**", COACH_OR_GYM),
            rule("PATCH /api/package-cancellations/*/decide", COACH_OR_GYM),
            // A coach's package catalogue, which the employing gym also
            // administers — it can create one through
            // /api/gyms/*/coaches/*/packages, so retiring one belongs with it.
            // coachPackageOwnedBy scopes it to that gym's own coaches.
            rule("/api/packages/**", COACH_OR_GYM),
            rule("/api/membership-tiers/**", GYM),
            rule("/api/client-packages/**", CLIENT),
            rule("/api/client-memberships/**", CLIENT),

            // ── hiring ─────────────────────────────────────────────────────
            rule("GET /api/positions/open", COACH),
            rule("POST /api/positions/*/applications", COACH),
            rule("GET /api/positions/*/applications", GYM),
            rule("PATCH /api/positions/*/close", GYM),
            rule("PATCH /api/applications/*/review", GYM),
            rule("PATCH /api/invitations/*/respond", COACH),
            // ...and the client it was sent to is the one who answers, exactly
            // as the invited coach answers a gym's invitation one line above.
            rule("PATCH /api/inquiries/*/respond", CLIENT),
            rule("/api/positions/**", GYM),
            rule("/api/applications/**", GYM),
            rule("/api/invitations/**", COACH_OR_GYM),
            rule("/api/inquiries/**", CLIENT_OR_COACH),

            // ── money ──────────────────────────────────────────────────────
            // Raising a dispute is the buyer's; resolving is ADMIN and is
            // pinned in SecurityConfig, which runs before this.
            rule("POST /api/disputes", CLIENT),
            rule("GET /api/disputes/booking/*", ANY),
            rule("PATCH /api/disputes/*/redeem", CLIENT),
            // The gateway's callback. ANY rather than a role because the caller
            // is not an account at all — it arrives unauthenticated, which
            // RoleGuard leaves to the route rules (SecurityConfig permits it),
            // and its credential is the signature over the body. Spelled out
            // rather than left to the /api/payments/** default below so that
            // "this endpoint is deliberately open" is a decision on the record.
            rule("POST /api/payments/webhook", ANY),
            rule("GET /api/payments/booking/*", ANY),
            rule("POST /api/penalty-charges/*/appeals", ANY),
            rule("GET /api/penalty-charges/*/appeals", ANY),
            rule("POST /api/promo-codes/validate", CLIENT),
            rule("/api/disputes/**", ANY),
            rule("/api/penalty-charges/**", ANY),
            rule("/api/payments/**", ANY),

            // ── waitlist ───────────────────────────────────────────────────
            rule("/api/waitlist/**", CLIENT),

            // ── QR ─────────────────────────────────────────────────────────
            // The holder is a client; the scanner is the staff side.
            rule("POST /api/qr/verify", COACH_OR_GYM),
            rule("/api/qr/**", COACH_OR_GYM),

            // ── the client's own integrations ──────────────────────────────
            // Strava's webhook: no account calls it (SecurityConfig permits
            // it); its trust model is in StravaWebhookService.
            rule("/api/fitness/strava/webhook", ANY),
            // WHOOP's webhook (phase_cg): public too, and signed — see
            // WhoopWebhookService.
            rule("/api/fitness/whoop/webhook", ANY),
            rule("/api/fitness/**", CLIENT),
            rule("/api/loyalty-perks/**", CLIENT),
            // The one exception in a client-owned family: an annotation is
            // written *by the coach* on the client's reading, and the
            // controller takes the author from the session with
            // requireOwnCoachProfile — so under CLIENT the POST could be
            // called by nobody at all, the client refused there and the coach
            // refused here. OwnershipGuard already scopes it by relationship:
            // healthMetricId resolves to its client and goes through
            // mayReachClient. The rest of the family stays the client's.
            rule("/api/health-metrics/*/annotations", CLIENT_OR_COACH),
            rule("/api/health-metrics/**", CLIENT),
            // The counterpart to the POST above: whoever did not propose is
            // the one who answers, so a client approving a coach's proposed
            // time is the normal case and COACH refused it outright.
            rule("/api/reschedule-requests/**", CLIENT_OR_COACH),
            rule("/api/package-cancellations/**", COACH_OR_GYM),

            // ── catalogue reads ────────────────────────────────────────────
            rule("GET /api/specialties", ANY),
            rule("GET /api/session-types", ANY),
            rule("GET /api/session-count-options", ANY),
            // The Token store's prices (phase_bu) — what anyone signed in may
            // be told; buying is under the client's own /tokens path.
            rule("GET /api/tokens/store", ANY),
            rule("GET /api/hero-slides", ANY),
            // Home-page banners (phase_bw). Every role has a home page; the
            // controller picks the audience from the session, never the
            // request, so this cannot be used to read another role's banners.
            // Writing them is /api/admin/banners/** — ADMIN_ONLY above.
            rule("GET /api/banners/home", ANY),
            // Explore leaderboards (phase_bx). Public profile cards only —
            // rank, name, image — ranked server-side; no parameters, so there
            // is nothing a caller can steer. Only the client app shows them,
            // but a coach or gym reading who is on them learns nothing private.
            rule("GET /api/explore/leaderboards", ANY),
            // The welcome slideshow is the platform's, not any one gym's, and
            // the only screen that edits it is admin's. This said GYM until
            // 2026-09-12, which let every gym manager replace the artwork every
            // visitor sees first.
            rule("PUT /api/hero-slides/*", ADMIN_ONLY)
    );

    /**
     * The roles allowed to call this endpoint, or empty when no rule covers it.
     *
     * <p>Empty is a refusal, not a shrug — see the class comment.
     */
    public static Optional<Set<UserRole>> rolesFor(String method, String path) {
        for (Rule r : RULES) {
            if (!r.methods().isEmpty() && !r.methods().contains(method)) continue;
            if (MATCHER.match(r.pattern(), path)) return Optional.of(r.roles());
        }
        return Optional.empty();
    }

    /** For the audit document and the coverage test. */
    public static List<Rule> rules() {
        return RULES;
    }
}
