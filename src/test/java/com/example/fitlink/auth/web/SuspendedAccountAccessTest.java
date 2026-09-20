package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.user.model.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The allowlist a suspended coach's or gym's session is held to (owner decision
 * 2026-09-19), and that nobody else is held to it. Over HTTP in
 * SuspendedStaffScannerOnlyIT.
 */
class SuspendedAccountAccessTest {

    private static boolean decide(Authentication auth, String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        return SuspendedAccountAccess.manager()
                .check(() -> auth, new RequestAuthorizationContext(request)).isGranted();
    }

    private static Authentication signedIn(UserRole role, boolean suspended) {
        return new UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(7L, "x@example.test", role, 9L, suspended), null,
                AuthorityUtils.createAuthorityList("ROLE_" + role.name()));
    }

    @Test
    void suspendedReachesOnlyTheList() {
        Authentication coach = signedIn(UserRole.COACH, true);
        for (String[] ok : List.of(new String[] {"GET", "/api/auth/me"},
                new String[] {"GET", "/api/auth/account-status"}, new String[] {"POST", "/api/auth/logout"},
                new String[] {"POST", "/api/auth/logout-all"}, new String[] {"GET", "/api/auth/sessions"},
                new String[] {"POST", "/api/qr/verify"})) {
            assertThat(decide(coach, ok[0], ok[1])).as(ok[0] + " " + ok[1]).isTrue();
        }
        for (String[] no : List.of(new String[] {"GET", "/api/coaches/1"},
                new String[] {"GET", "/api/qr/verify"}, new String[] {"DELETE", "/api/auth/me"},
                new String[] {"GET", "/api/auth/me/extra"}, new String[] {"POST", "/api/users/7/appeals"},
                new String[] {"GET", "/api/notifications"})) {
            assertThat(decide(coach, no[0], no[1])).as(no[0] + " " + no[1]).isFalse();
        }
    }

    @Test
    void suspendedGymAlsoAssignsPackageSessions() {
        Authentication gym = signedIn(UserRole.GYM_MANAGER, true);
        Authentication coach = signedIn(UserRole.COACH, true);
        for (String[] gymOnly : List.of(new String[] {"GET", "/api/bookings/gym/3/pending-assignments"},
                new String[] {"PATCH", "/api/bookings/55/reassign-coach"},
                new String[] {"PATCH", "/api/bookings/55/confirm-assignment"},
                new String[] {"GET", "/api/gyms/3/coaches"})) {
            assertThat(decide(gym, gymOnly[0], gymOnly[1])).as("gym " + gymOnly[0] + " " + gymOnly[1]).isTrue();
            assertThat(decide(coach, gymOnly[0], gymOnly[1])).as("coach " + gymOnly[0] + " " + gymOnly[1])
                    .isFalse();
        }
        for (String[] no : List.of(new String[] {"GET", "/api/gyms/3"},
                new String[] {"GET", "/api/gyms/3/coaches/4/packages"},
                new String[] {"POST", "/api/bookings/55/reassign-coach"},
                new String[] {"GET", "/api/client-packages/gym/3/pending-assignments"})) {
            assertThat(decide(gym, no[0], no[1])).as(no[0] + " " + no[1]).isFalse();
        }
    }

    @Test
    void everySuspendedAccountMayAppeal() {
        for (UserRole role : new UserRole[] {UserRole.CLIENT, UserRole.COACH, UserRole.GYM_MANAGER}) {
            Authentication a = signedIn(role, true);
            assertThat(decide(a, "GET", "/api/auth/suspension-appeals")).as(role.name()).isTrue();
            assertThat(decide(a, "POST", "/api/auth/suspension-appeals")).as(role.name()).isTrue();
            assertThat(decide(a, "DELETE", "/api/auth/suspension-appeals")).as(role.name()).isFalse();
        }
    }

    @Test
    void suspendedClientAppealsButHasNoScanner() {
        Authentication client = signedIn(UserRole.CLIENT, true);
        assertThat(decide(client, "GET", "/api/auth/me")).isTrue();
        assertThat(decide(client, "GET", "/api/auth/account-status")).isTrue();
        assertThat(decide(client, "POST", "/api/auth/logout")).isTrue();
        assertThat(decide(client, "POST", "/api/qr/verify")).isFalse();
        assertThat(decide(client, "GET", "/api/users/7/client-profile")).isFalse();
        assertThat(decide(client, "GET", "/api/notifications")).isFalse();
        // Never signed in while suspended; were one to get here, nothing.
        assertThat(decide(signedIn(UserRole.ADMIN, true), "GET", "/api/auth/me")).isFalse();
    }

    @Test
    void accountsInGoodStandingAreNotRestricted() {
        assertThat(decide(signedIn(UserRole.COACH, false), "GET", "/api/coaches/1")).isTrue();
        assertThat(decide(signedIn(UserRole.CLIENT, false), "GET", "/api/clients/1")).isTrue();
    }

    @Test
    void anonymousIsRefusedAsAuthenticatedRefusesIt() {
        Authentication anonymous = new AnonymousAuthenticationToken("k", "anonymousUser",
                AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
        assertThat(decide(anonymous, "GET", "/api/coaches/1")).isFalse();
        assertThat(decide(null, "GET", "/api/coaches/1")).isFalse();
    }
}
