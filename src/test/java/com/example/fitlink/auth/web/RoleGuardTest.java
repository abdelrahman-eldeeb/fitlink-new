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
