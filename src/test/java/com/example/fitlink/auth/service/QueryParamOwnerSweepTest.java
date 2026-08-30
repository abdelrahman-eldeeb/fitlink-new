package com.example.fitlink.auth.service;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Covers {@link SessionOwnership#requireOwnUserId}, added for the endpoints
 * that key on the account rather than on a client or coach profile.
 *
 * <p>The fitness connections are why it exists. They took {@code userId} as a
 * query parameter with no owner in the path at all, so `OwnershipGuard` — which
 * reads path variables only — never saw it: any signed-in account could list
 * another account's linked providers, sever one, or start an OAuth connect
 * bound to somebody else's account.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QueryParamOwnerSweepTest {

    private static final Long MY_USER_ID = 7L;
    private static final Long ANOTHER_USER = 8L;
    private static final Long MY_CLIENT_PROFILE = 3L;
    private static final Long MY_COACH_PROFILE = 9L;

    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private CoachProfileRepository coachProfileRepository;
    @InjectMocks private SessionOwnership sessionOwnership;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void signedInAs(UserRole role) {
        var principal = new AuthenticatedUser(MY_USER_ID, "me@example.com", role, 1L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, java.util.List.of()));
        ClientProfile client = new ClientProfile();
        client.setId(MY_CLIENT_PROFILE);
        when(clientProfileRepository.findByUserId(MY_USER_ID)).thenReturn(Optional.of(client));
        CoachProfile coach = new CoachProfile();
        coach.setId(MY_COACH_PROFILE);
        when(coachProfileRepository.findByUserId(MY_USER_ID)).thenReturn(Optional.of(coach));
    }

    @Test
    @DisplayName("my own user id is allowed")
    void ownUserIdAllowed() {
        signedInAs(UserRole.CLIENT);

        assertThat(sessionOwnership.requireOwnUserId(MY_USER_ID)).isEqualTo(MY_USER_ID);
    }

    @Test
    @DisplayName("THE EXPLOIT: another account's user id is refused")
    void anotherUserIdRefused() {
        signedInAs(UserRole.CLIENT);

        assertThatThrownBy(() -> sessionOwnership.requireOwnUserId(ANOTHER_USER))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("omitting it resolves to me, so the app can stop sending it")
    void absentResolvesToMe() {
        signedInAs(UserRole.CLIENT);

        assertThat(sessionOwnership.requireOwnUserId(null)).isEqualTo(MY_USER_ID);
    }

    @Test
    @DisplayName("works for any role — a connection belongs to the account, not a profile")
    void anyRole() {
        signedInAs(UserRole.COACH);
        assertThat(sessionOwnership.requireOwnUserId(MY_USER_ID)).isEqualTo(MY_USER_ID);

        SecurityContextHolder.clearContext();
        signedInAs(UserRole.GYM_MANAGER);
        assertThat(sessionOwnership.requireOwnUserId(MY_USER_ID)).isEqualTo(MY_USER_ID);
    }

    @Test
    @DisplayName("an admin keeps explicit addressing, as everywhere else")
    void adminPassesThrough() {
        signedInAs(UserRole.ADMIN);

        assertThat(sessionOwnership.requireOwnUserId(ANOTHER_USER)).isEqualTo(ANOTHER_USER);
    }

    @Test
    @DisplayName("unauthenticated is refused rather than defaulting to anyone")
    void unauthenticatedRefused() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> sessionOwnership.requireOwnUserId(MY_USER_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("a coach cannot rate as the client — the counterparty case the sweep found")
    void coachCannotActAsClient() {
        // The rating services check the body's client against the rated record,
        // and the guard admits every party to that record — for a booking, the
        // client, the coach AND the coach's gym manager. So the second check
        // alone let a coach submit the client's rating of them.
        signedInAs(UserRole.COACH);

        assertThatThrownBy(() -> sessionOwnership.requireOwnClientProfile(MY_CLIENT_PROFILE))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("a client cannot annotate as their coach")
    void clientCannotActAsCoach() {
        signedInAs(UserRole.CLIENT);

        assertThatThrownBy(() -> sessionOwnership.requireOwnCoachProfile(MY_COACH_PROFILE))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
