package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.repository.AccessLinkRepository;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The one relationship {@link OwnershipGuard} did not know about: a coach's
 * employing gym.
 *
 * <h2>Why this exists</h2>
 * {@code ownsCoachProfile} compares identities, which is right for a coach's
 * own data and was wrong for the routes a gym actually runs — its timetable,
 * its desk cash, the packages it sells on an affiliated coach's behalf. Six
 * screens answered 404 on that disagreement while the code beside it said the
 * opposite: {@code bookingVisibleTo} admits the manager because "the gym
 * settles cash and assigns coaches for its affiliated staff", and
 * {@code POST /api/gyms/{gymId}/coaches/{coachProfileId}/packages} exists for
 * no other purpose.
 *
 * <h2>What is worth asserting</h2>
 * Not that the gym gets in — that is one line. That it gets in <em>only</em>
 * on the listed routes and <em>only</em> for its own coaches, because widening
 * an ownership rule is the failure direction that leaks rather than the one
 * that merely annoys. Every test below has a matching refusal.
 */
class OwnershipGuardAffiliatedGymTest {

    private static final long MANAGER_USER = 7L;
    private static final long COACH_PROFILE = 6L;

    private AccessLinkRepository accessLinks;
    private GymRepository gyms;
    private OwnershipGuard guard;

    @BeforeEach
    void setUp() {
        accessLinks = mock(AccessLinkRepository.class);
        var clients = mock(ClientProfileRepository.class);
        var coaches = mock(CoachProfileRepository.class);
        gyms = mock(GymRepository.class);
        // Nobody in these tests owns anything by identity; the question is
        // whether affiliation alone gets them in, and where.
        when(clients.findById(anyLong())).thenReturn(Optional.empty());
        when(coaches.findById(anyLong())).thenReturn(Optional.empty());
        when(gyms.findById(anyLong())).thenReturn(Optional.empty());
        guard = new OwnershipGuard(clients, coaches, gyms, accessLinks);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void signedInAs(UserRole role) {
        var principal = new AuthenticatedUser(MANAGER_USER, "me@example.com", role, 1L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, java.util.List.of()));
    }

    /** {@code affiliated} is what the coach→gym lookup will answer. */
    private void affiliation(boolean affiliated) {
        when(accessLinks.coachAffiliatedWithManager(anyLong(), anyLong()))
                .thenReturn(affiliated ? 1L : 0L);
    }

    /** Makes {@code managesGym} answer yes for exactly this gym. */
    private void managesGym(long gymId) {
        var manager = new User();
        manager.setId(MANAGER_USER);
        var gym = new Gym();
        gym.setManager(manager);
        when(gyms.findById(gymId)).thenReturn(Optional.of(gym));
    }

    private boolean call(String method, String path, Map<String, String> vars) {
        var request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, vars);
        return guard.preHandle(request, new MockHttpServletResponse(), new Object());
    }

    private boolean coachRoute(String method, String path) {
        return call(method, path, Map.of("coachProfileId", String.valueOf(COACH_PROFILE)));
    }

    @Nested
    @DisplayName("a gym reaching into a coach it employs")
    class ItsOwnCoach {

        @BeforeEach
        void affiliated() {
            signedInAs(UserRole.GYM_MANAGER);
            affiliation(true);
        }

        @Test
        @DisplayName("runs the timetable that coach works to")
        void timetable() {
            assertThat(coachRoute("PUT", "/api/coaches/6/working-hours")).isTrue();
            assertThat(coachRoute("GET", "/api/coaches/6/availability")).isTrue();
        }

        @Test
        @DisplayName("settles the cash handed over at its desk, and sees who holds a package")
        void moneyAndClients() {
            assertThat(coachRoute("GET", "/api/coaches/6/session-payments/pending")).isTrue();
            assertThat(coachRoute("GET", "/api/coaches/6/package-clients")).isTrue();
        }

        @Test
        @DisplayName("reads that coach's diary, which is not under /api/coaches at all")
        void diary() {
            assertThat(coachRoute("GET", "/api/bookings/coach/6")).isTrue();
        }

        @Test
        @DisplayName("sells a package on their behalf, through the gym's own path")
        void packagesThroughTheGymPath() {
            // Two owner ids in one path — the gym's and the coach's — and both
            // are checked. This is the path segmentAfterId cannot see, because
            // it anchors on /api/coaches/ and this one does not start there.
            managesGym(3L);
            assertThat(call("POST", "/api/gyms/3/coaches/6/packages",
                    Map.of("gymId", "3", "coachProfileId", "6"))).isTrue();
        }

        @Test
        @DisplayName("but not through another gym's, even for a coach it does employ")
        void notThroughSomebodyElsesGym() {
            managesGym(3L);   // this manager runs gym 3, and the path names 9
            assertThat(call("POST", "/api/gyms/9/coaches/6/packages",
                    Map.of("gymId", "9", "coachProfileId", "6"))).isFalse();
        }

        @Test
        @DisplayName("manages its roster: what the coach keeps of a session, and letting them go")
        void roster() {
            managesGym(3L);
            assertThat(call("PATCH", "/api/gyms/3/coaches/6/session-share",
                    Map.of("gymId", "3", "coachProfileId", "6"))).isTrue();
            assertThat(call("PATCH", "/api/gyms/3/coaches/6/remove",
                    Map.of("gymId", "3", "coachProfileId", "6"))).isTrue();
        }

        @Test
        @DisplayName("but not the coach's own business — earnings stay theirs")
        void notTheCoachsOwnBusiness() {
            assertThat(coachRoute("GET", "/api/coaches/6/earnings")).isFalse();
            assertThat(coachRoute("GET", "/api/coaches/6/diet-templates")).isFalse();
            assertThat(coachRoute("POST", "/api/coaches/6/portfolio")).isFalse();
            assertThat(coachRoute("PUT", "/api/coaches/6/pricing")).isFalse();
        }

        @Test
        @DisplayName("and a segment that merely starts like one on the list is not on it")
        void prefixesAreNotMembership() {
            assertThat(coachRoute("GET", "/api/coaches/6/availability-report")).isFalse();
            assertThat(coachRoute("GET", "/api/coaches/6/packages-revenue")).isFalse();
        }
    }

    @Nested
    @DisplayName("a gym reaching into a coach it does not employ")
    class SomebodyElsesCoach {

        @BeforeEach
        void unaffiliated() {
            signedInAs(UserRole.GYM_MANAGER);
            affiliation(false);
        }

        @Test
        @DisplayName("is refused on every route the employing gym would get")
        void refusedEverywhere() {
            assertThat(coachRoute("PUT", "/api/coaches/6/working-hours")).isFalse();
            assertThat(coachRoute("GET", "/api/coaches/6/session-payments/pending")).isFalse();
            assertThat(coachRoute("GET", "/api/coaches/6/package-clients")).isFalse();
            assertThat(coachRoute("GET", "/api/bookings/coach/6")).isFalse();
        }

        @Test
        @DisplayName("and cannot set the share of, or remove, a coach it does not employ")
        void notSomebodyElsesRoster() {
            managesGym(3L);
            assertThat(call("PATCH", "/api/gyms/3/coaches/6/session-share",
                    Map.of("gymId", "3", "coachProfileId", "6"))).isFalse();
            assertThat(call("PATCH", "/api/gyms/3/coaches/6/remove",
                    Map.of("gymId", "3", "coachProfileId", "6"))).isFalse();
        }

        @Test
        @DisplayName("but still reads what any signed-in account may read")
        void publicReadsSurvive() {
            assertThat(coachRoute("GET", "/api/coaches/6/availability")).isTrue();
            assertThat(coachRoute("GET", "/api/coaches/6/packages")).isTrue();
        }
    }

    @Nested
    @DisplayName("the seam is the gym's alone")
    class NotOtherRoles {

        @Test
        @DisplayName("a client cannot reach a coach's routes by being affiliated with nothing")
        void clientGetsNothing() {
            signedInAs(UserRole.CLIENT);
            affiliation(true);   // even if the lookup would say yes, role gates it
            assertThat(coachRoute("PUT", "/api/coaches/6/working-hours")).isFalse();
            assertThat(coachRoute("GET", "/api/coaches/6/session-payments/pending")).isFalse();
        }

        @Test
        @DisplayName("nor can another coach")
        void otherCoachGetsNothing() {
            signedInAs(UserRole.COACH);
            affiliation(true);
            assertThat(coachRoute("PUT", "/api/coaches/6/working-hours")).isFalse();
        }
    }
}
