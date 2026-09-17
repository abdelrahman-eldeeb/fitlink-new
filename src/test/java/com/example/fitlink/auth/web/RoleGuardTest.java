package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.user.model.UserRole;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The role-escalation attempts: an actor of one kind reaching for another
 * kind's operations.
 *
 * <p>These are the cases ownership cannot answer. A coach calling a client-only
 * endpoint is not asking for a record that belongs to someone else — often
 * there is no record in the path at all — so OwnershipGuard has nothing to
 * refuse and, before {@link RoleGuard}, nothing did.
 *
 * <p>Every refusal asserts the handler was not reached ({@code preHandle}
 * returning false is what stops the chain), not merely that a status was set.
 */
class RoleGuardTest {

    private RoleGuard guard;

    @BeforeEach
    void setUp() {
        guard = new RoleGuard(new com.example.fitlink.common.audit.AuditLog());
        ReflectionTestUtils.setField(guard, "mode", "enforce");
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void signedInAs(UserRole role) {
        var principal = new AuthenticatedUser(7L, "me@example.com", role, 1L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, java.util.List.of()));
    }

    private boolean call(String method, String path) {
        var request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        return guard.preHandle(request, new MockHttpServletResponse(), new Object());
    }

    private MockHttpServletResponse callFor(String method, String path) {
        var request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        var response = new MockHttpServletResponse();
        guard.preHandle(request, response, new Object());
        return response;
    }

    @Nested
    @DisplayName("a client reaching for staff operations")
    class ClientEscalating {

        @Test
        @DisplayName("THE LEAK: the client directory is not browsable by a client")
        void clientCannotBrowseClientDirectory() {
            signedInAs(UserRole.CLIENT);
            // No id in the path, so OwnershipGuard never had anything to pin —
            // every signed-in account could read every client's name and gender.
            assertThat(call("GET", "/api/clients/search")).isFalse();
        }

        @Test
        @DisplayName("cannot complete a booking")
        void clientCannotComplete() {
            signedInAs(UserRole.CLIENT);
            assertThat(call("PATCH", "/api/bookings/55/complete")).isFalse();
        }

        @Test
        @DisplayName("cannot read a coach-only session note")
        void clientCannotReadSessionNote() {
            signedInAs(UserRole.CLIENT);
            assertThat(call("GET", "/api/bookings/55/session-note")).isFalse();
        }

        @Test
        @DisplayName("cannot scan a QR credential")
        void clientCannotScan() {
            signedInAs(UserRole.CLIENT);
            assertThat(call("POST", "/api/qr/verify")).isFalse();
        }

        @Test
        @DisplayName("cannot review a coach's job application")
        void clientCannotReviewApplication() {
            signedInAs(UserRole.CLIENT);
            assertThat(call("PATCH", "/api/applications/12/review")).isFalse();
        }

        @Test
        @DisplayName("but keeps its own operations")
        void clientKeepsOwnOperations() {
            signedInAs(UserRole.CLIENT);
            assertThat(call("POST", "/api/bookings")).isTrue();
            assertThat(call("PATCH", "/api/bookings/55/cancel")).isTrue();
            assertThat(call("POST", "/api/waitlist/55/confirm-slot")).isTrue();
            assertThat(call("GET", "/api/coaches/recommended")).isTrue();
        }
    }

    @Nested
    @DisplayName("a coach reaching for client and gym operations")
    class CoachEscalating {

        @Test
        @DisplayName("cannot book a session as a client")
        void coachCannotBook() {
            signedInAs(UserRole.COACH);
            assertThat(call("POST", "/api/bookings")).isFalse();
        }

        @Test
        @DisplayName("cannot purchase a package")
        void coachCannotPurchase() {
            signedInAs(UserRole.COACH);
            assertThat(call("POST", "/api/client-packages/purchase")).isFalse();
        }

        @Test
        @DisplayName("cannot confirm a waitlist offer")
        void coachCannotConfirmWaitlist() {
            signedInAs(UserRole.COACH);
            assertThat(call("POST", "/api/waitlist/55/confirm-slot")).isFalse();
        }

        @Test
        @DisplayName("cannot review its own job application")
        void coachCannotReviewApplication() {
            signedInAs(UserRole.COACH);
            assertThat(call("PATCH", "/api/applications/12/review")).isFalse();
        }

        @Test
        @DisplayName("but keeps its own operations")
        void coachKeepsOwnOperations() {
            signedInAs(UserRole.COACH);
            assertThat(call("PATCH", "/api/bookings/55/complete")).isTrue();
            assertThat(call("GET", "/api/bookings/55/session-note")).isTrue();
            assertThat(call("GET", "/api/coaches/9/earnings")).isTrue();
            assertThat(call("POST", "/api/positions/3/applications")).isTrue();
        }
    }

    @Nested
    @DisplayName("a gym reaching for coach and client operations")
    class GymEscalating {

        @Test
        @DisplayName("cannot complete a booking in the coach's place")
        void gymCannotComplete() {
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("PATCH", "/api/bookings/55/complete")).isFalse();
        }

        @Test
        @DisplayName("cannot replace the platform's welcome artwork")
        void gymCannotReplaceHeroSlide() {
            signedInAs(UserRole.GYM_MANAGER);
            // Allowed until 2026-09-12: the rule said GYM, and the slideshow is
            // every visitor's first screen, not the gym's own page.
            assertThat(call("PUT", "/api/hero-slides/COACH")).isFalse();
        }

        @Test
        @DisplayName("cannot read a coach's private session note")
        void gymCannotReadSessionNote() {
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("GET", "/api/bookings/55/session-note")).isFalse();
        }

        @Test
        @DisplayName("cannot apply to its own job posting")
        void gymCannotApply() {
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("POST", "/api/positions/3/applications")).isFalse();
        }

        @Test
        @DisplayName("but keeps its own operations")
        void gymKeepsOwnOperations() {
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("PATCH", "/api/applications/12/review")).isTrue();
            assertThat(call("POST", "/api/qr/verify")).isTrue();
            assertThat(call("GET", "/api/gyms/4/revenue")).isTrue();
        }
    }

    @Nested
    @DisplayName("the administrative surface")
    class Administrative {

        @Test
        @DisplayName("no non-admin role reaches it, whichever one asks")
        void nobodyElseReachesAdmin() {
            for (UserRole role : new UserRole[]{
                    UserRole.CLIENT, UserRole.COACH, UserRole.GYM_MANAGER}) {
                signedInAs(role);
                assertThat(call("GET", "/api/admin/users"))
                        .as("%s reaching /api/admin/users", role).isFalse();
                assertThat(call("POST", "/api/auth/admin/admins"))
                        .as("%s minting an admin", role).isFalse();
            }
        }

        @Test
        @DisplayName("an admin passes through everything, as in OwnershipGuard")
        void adminShortCircuits() {
            signedInAs(UserRole.ADMIN);
            assertThat(call("GET", "/api/admin/users")).isTrue();
            assertThat(call("POST", "/api/bookings")).isTrue();
            assertThat(call("GET", "/api/clients/search")).isTrue();
            assertThat(call("POST", "/api/some-endpoint-with-no-rule")).isTrue();
        }
    }

    @Nested
    @DisplayName("failing closed")
    class FailingClosed {

        @Test
        @DisplayName("an endpoint no rule covers is refused for every role")
        void unknownEndpointRefused() {
            for (UserRole role : new UserRole[]{
                    UserRole.CLIENT, UserRole.COACH, UserRole.GYM_MANAGER}) {
                signedInAs(role);
                assertThat(call("POST", "/api/newly-added-thing"))
                        .as("%s on an unruled endpoint", role).isFalse();
            }
        }

        @Test
        @DisplayName("a refusal is 403, not 404 — this is role, not resource existence")
        void refusalIsForbidden() {
            signedInAs(UserRole.CLIENT);
            assertThat(callFor("GET", "/api/clients/search").getStatus())
                    .isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }

        @Test
        @DisplayName("an unauthenticated request is left to the route rules")
        void anonymousPassesThrough() {
            SecurityContextHolder.clearContext();
            assertThat(call("POST", "/api/auth/login/password")).isTrue();
        }
    }

    /**
     * The shape of mistake that produces a 403 on a working feature.
     *
     * <p>A single-segment pattern does not cover a deeper path, so a
     * client-facing endpoint one level below one of them falls through to the
     * catch-all underneath and is claimed for the owning role. Nothing in
     * {@code RolePolicyCoverageTest} catches it: every endpoint <em>has</em> a
     * rule, and the rule is simply the wrong one. This is what driving the
     * screens is for.
     */
    @Nested
    @DisplayName("client-facing reads under a coach")
    class PublicCoachReads {

        @Test
        @DisplayName("a client can list a coach's slots, open ones and taken ones")
        void clientMaySeeSlots() {
            signedInAs(UserRole.CLIENT);
            assertThat(call("GET", "/api/coaches/6/availability")).isTrue();
            // US-43a — the waitlist list. This one was refused: the pattern
            // above matches a single segment, so "/all" hit the "/api/coaches/**"
            // catch-all and the client's whole booking panel answered 403.
            assertThat(call("GET", "/api/coaches/6/availability/all")).isTrue();
        }

        @Test
        @DisplayName("and the coach's portfolio, which the profile screen shows them")
        void clientMaySeePortfolio() {
            signedInAs(UserRole.CLIENT);
            assertThat(call("GET", "/api/coaches/6/portfolio")).isTrue();
            // Reads only — putting a photo there is still the coach's alone.
            assertThat(call("POST", "/api/coaches/6/portfolio")).isFalse();
            assertThat(call("DELETE", "/api/coaches/6/portfolio/3")).isFalse();
        }

        @Test
        @DisplayName("but a coach's own data underneath is still theirs")
        void clientMayNotSeeCoachOnlyData() {
            signedInAs(UserRole.CLIENT);
            assertThat(call("GET", "/api/coaches/6/earnings")).isFalse();
            assertThat(call("POST", "/api/coaches/6/availability")).isFalse();
        }
    }

    /**
     * The five wrong entries the frontend call surface turned up (§6s).
     *
     * <p>Same shape as {@link PublicCoachReads} above, and the same lesson: a
     * rule existed for every one of these, so coverage was satisfied and the
     * unit tests all passed while five screens were dead. What settled each was
     * the caller — which is in the other repo, and is why
     * {@link FrontendCallSurfaceTest} exists. These pin the answers so the
     * snapshot is not the only thing holding them.
     */
    @Nested
    @DisplayName("both parties to a shared workflow")
    class SharedWorkflows {

        @Test
        @DisplayName("either side of a booking proposes a reschedule, and the other answers")
        void bothSidesReschedule() {
            signedInAs(UserRole.COACH);
            assertThat(call("POST", "/api/bookings/55/reschedule-requests")).isTrue();
            signedInAs(UserRole.CLIENT);
            assertThat(call("POST", "/api/bookings/55/reschedule-requests")).isTrue();
            assertThat(call("PATCH", "/api/reschedule-requests/9/approve")).isTrue();
            assertThat(call("PATCH", "/api/reschedule-requests/9/reject")).isTrue();
            // Still nobody else's: the gym is not a party to the session.
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("PATCH", "/api/reschedule-requests/9/approve")).isFalse();
        }

        @Test
        @DisplayName("the gym confirms a pending assignment as well as reassigning it")
        void gymConfirmsAssignment() {
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("PATCH", "/api/bookings/55/confirm-assignment")).isTrue();
            assertThat(call("PATCH", "/api/bookings/55/reassign-coach")).isTrue();
            signedInAs(UserRole.COACH);
            assertThat(call("PATCH", "/api/bookings/55/confirm-assignment")).isTrue();
            // Confirming is not completing, which stays the coach's alone.
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("PATCH", "/api/bookings/55/complete")).isFalse();
        }

        @Test
        @DisplayName("a client confirms attending a class, which is what unlocks rating it")
        void clientConfirmsAttendance() {
            signedInAs(UserRole.CLIENT);
            assertThat(call("PATCH", "/api/classes/8/registrations/12/attend")).isTrue();
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("PATCH", "/api/classes/8/registrations/12/attend")).isTrue();
            // The roster and the class's capacity stay the staff's.
            signedInAs(UserRole.CLIENT);
            assertThat(call("GET", "/api/classes/8/registrations")).isFalse();
            assertThat(call("PATCH", "/api/classes/8/slots")).isFalse();
        }

        @Test
        @DisplayName("a coach annotates a client's health reading; the rest of the family is the client's")
        void coachAnnotatesHealthMetric() {
            signedInAs(UserRole.COACH);
            assertThat(call("POST", "/api/health-metrics/31/annotations")).isTrue();
            assertThat(call("GET", "/api/health-metrics/31/annotations")).isTrue();
            signedInAs(UserRole.CLIENT);
            assertThat(call("GET", "/api/health-metrics/31/annotations")).isTrue();
            // Only the annotations sub-path widened.
            signedInAs(UserRole.COACH);
            assertThat(call("DELETE", "/api/health-metrics/31")).isFalse();
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("POST", "/api/health-metrics/31/annotations")).isFalse();
        }
    }

    /**
     * The nine calls that were refused for something other than a wrong role
     * rule (§6t), and the role half of each fix.
     *
     * <p>These are the ones {@link FrontendCallSurfaceTest} could see but not
     * settle: it proves a role may reach an endpoint, and six of these were
     * refused a layer lower by {@link OwnershipGuard} instead — see
     * {@link OwnershipGuardAffiliatedGymTest} for that half. Both halves are
     * needed; either alone still 403s or 404s the screen.
     */
    @Nested
    @DisplayName("a gym operating the coaches it employs")
    class AffiliatedCoaches {

        @Test
        @DisplayName("runs their timetable and settles their desk cash")
        void gymOperatesItsCoaches() {
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("PATCH", "/api/coaches/6/availability/12")).isTrue();
            assertThat(call("DELETE", "/api/coaches/6/availability/12")).isTrue();
            assertThat(call("PUT", "/api/coaches/6/working-hours")).isTrue();
            assertThat(call("GET", "/api/coaches/6/session-payments/pending")).isTrue();
            assertThat(call("GET", "/api/coaches/6/package-clients")).isTrue();
            assertThat(call("GET", "/api/bookings/coach/6")).isTrue();
            assertThat(call("PATCH", "/api/packages/4/deactivate")).isTrue();
        }

        @Test
        @DisplayName("and the coach keeps all of it too")
        void coachKeepsTheSame() {
            signedInAs(UserRole.COACH);
            assertThat(call("PATCH", "/api/coaches/6/availability/12")).isTrue();
            assertThat(call("PUT", "/api/coaches/6/working-hours")).isTrue();
            assertThat(call("GET", "/api/bookings/coach/6")).isTrue();
            assertThat(call("PATCH", "/api/packages/4/deactivate")).isTrue();
        }

        @Test
        @DisplayName("but the coach's own business is not the gym's")
        void gymGetsNoMore() {
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("GET", "/api/coaches/6/earnings")).isFalse();
            assertThat(call("POST", "/api/coaches/6/availability")).isFalse();
            assertThat(call("PUT", "/api/coaches/6/pricing")).isFalse();
            assertThat(call("GET", "/api/coaches/6/diet-templates")).isFalse();
        }

        @Test
        @DisplayName("and none of it is a client's")
        void clientGetsNone() {
            signedInAs(UserRole.CLIENT);
            assertThat(call("PUT", "/api/coaches/6/working-hours")).isFalse();
            assertThat(call("GET", "/api/bookings/coach/6")).isFalse();
            assertThat(call("PATCH", "/api/packages/4/deactivate")).isFalse();
        }
    }

    @Nested
    @DisplayName("an inquiry runs coach to client")
    class Inquiries {

        @Test
        @DisplayName("the coach sends it and the client answers")
        void coachSendsClientAnswers() {
            signedInAs(UserRole.COACH);
            assertThat(call("POST", "/api/coaches/6/inquiries")).isTrue();
            signedInAs(UserRole.CLIENT);
            assertThat(call("PATCH", "/api/inquiries/9/respond")).isTrue();
        }

        @Test
        @DisplayName("and neither does the other's half")
        void neitherDoesTheOthersHalf() {
            // Both of these were true before, which is how the endpoint ended
            // up reachable by nobody: the role rule admitted the client, and
            // OwnershipGuard's coachProfileId check then refused them.
            signedInAs(UserRole.CLIENT);
            assertThat(call("POST", "/api/coaches/6/inquiries")).isFalse();
            signedInAs(UserRole.COACH);
            assertThat(call("PATCH", "/api/inquiries/9/respond")).isFalse();
        }

        @Test
        @DisplayName("and a gym is not part of it at all")
        void gymIsNotAParty() {
            signedInAs(UserRole.GYM_MANAGER);
            assertThat(call("POST", "/api/coaches/6/inquiries")).isFalse();
            assertThat(call("PATCH", "/api/inquiries/9/respond")).isFalse();
        }
    }

    @Nested
    @DisplayName("report mode")
    class ReportMode {

        @Test
        @DisplayName("logs the refusal but lets the request through")
        void reportModeAllows() {
            ReflectionTestUtils.setField(guard, "mode", "report");
            signedInAs(UserRole.CLIENT);
            assertThat(call("GET", "/api/clients/search")).isTrue();
            assertThat(call("POST", "/api/newly-added-thing")).isTrue();
        }

        @Test
        @DisplayName("anything that is not the word 'report' enforces")
        void unknownModeEnforces() {
            ReflectionTestUtils.setField(guard, "mode", "typo");
            signedInAs(UserRole.CLIENT);
            assertThat(call("GET", "/api/clients/search")).isFalse();
        }
    }
}
