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
import org.junit.jupiter.api.Nested;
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
 * The rule that one signed-in person cannot act as another.
 *
 * <p>These are regression tests for a live exploit, not hypotheticals.
 * {@code POST /api/classes/{id}/registrations} took its {@code clientProfileId}
 * from the request body, and OwnershipGuard reads path variables only — so any
 * signed-in client could register a stranger for a class and, on a card or
 * credit method, charge them for it. The reschedule endpoints were worse: they
 * took a {@code role} from the caller too, so the requester could approve their
 * own request while wearing the other party's identity.
 *
 * <p>Every "refused" case below asserts {@link ResourceNotFoundException}
 * rather than a 403, deliberately. Confirming that a profile exists but is not
 * yours is exactly what someone walking through id numbers wants to learn.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SessionOwnershipTest {

    private static final Long MY_USER_ID = 7L;
    private static final Long MY_CLIENT_PROFILE = 3L;
    private static final Long MY_COACH_PROFILE = 9L;
    private static final Long SOMEONE_ELSE = 2L;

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
    }

    private void myClientProfileIs(Long id) {
        ClientProfile profile = new ClientProfile();
        profile.setId(id);
        when(clientProfileRepository.findByUserId(MY_USER_ID)).thenReturn(Optional.of(profile));
    }

    private void myCoachProfileIs(Long id) {
        CoachProfile profile = new CoachProfile();
        profile.setId(id);
        when(coachProfileRepository.findByUserId(MY_USER_ID)).thenReturn(Optional.of(profile));
    }

    @Nested
    @DisplayName("acting as a client")
    class AsClient {

        @Test
        @DisplayName("claiming my own profile is allowed")
        void ownProfileAllowed() {
            signedInAs(UserRole.CLIENT);
            myClientProfileIs(MY_CLIENT_PROFILE);

            assertThat(sessionOwnership.requireOwnClientProfile(MY_CLIENT_PROFILE))
                    .isEqualTo(MY_CLIENT_PROFILE);
        }

        @Test
        @DisplayName("claiming nobody falls back to me, rather than to whoever was asked for")
        void nullClaimResolvesToSelf() {
            signedInAs(UserRole.CLIENT);
            myClientProfileIs(MY_CLIENT_PROFILE);

            assertThat(sessionOwnership.requireOwnClientProfile(null))
                    .isEqualTo(MY_CLIENT_PROFILE);
        }

        @Test
        @DisplayName("THE EXPLOIT: claiming another client's profile is refused")
        void otherProfileRefused() {
            signedInAs(UserRole.CLIENT);
            myClientProfileIs(MY_CLIENT_PROFILE);

            assertThatThrownBy(() -> sessionOwnership.requireOwnClientProfile(SOMEONE_ELSE))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("a coach cannot act as a client at all")
        void coachCannotActAsClient() {
            signedInAs(UserRole.COACH);

            assertThatThrownBy(() -> sessionOwnership.requireOwnClientProfile(SOMEONE_ELSE))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("a CLIENT role with no client profile row is refused, not passed through")
        void missingProfileRefused() {
            signedInAs(UserRole.CLIENT);
            when(clientProfileRepository.findByUserId(MY_USER_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> sessionOwnership.requireOwnClientProfile(null))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("acting as a coach")
    class AsCoach {

        @Test
        void ownProfileAllowed() {
            signedInAs(UserRole.COACH);
            myCoachProfileIs(MY_COACH_PROFILE);

            assertThat(sessionOwnership.requireOwnCoachProfile(MY_COACH_PROFILE))
                    .isEqualTo(MY_COACH_PROFILE);
        }

        @Test
        @DisplayName("applying to a position as a rival coach is refused")
        void otherProfileRefused() {
            signedInAs(UserRole.COACH);
            myCoachProfileIs(MY_COACH_PROFILE);

            assertThatThrownBy(() -> sessionOwnership.requireOwnCoachProfile(SOMEONE_ELSE))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void clientCannotActAsCoach() {
            signedInAs(UserRole.CLIENT);

            assertThatThrownBy(() -> sessionOwnership.requireOwnCoachProfile(MY_COACH_PROFILE))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("resolving which side of a booking the caller is")
    class Party {

        @Test
        @DisplayName("a client gets the CLIENT role from the session, not from the request")
        void clientGetsClientRole() {
            signedInAs(UserRole.CLIENT);
            myClientProfileIs(MY_CLIENT_PROFILE);

            var party = sessionOwnership.requireOwnParty(MY_CLIENT_PROFILE);

            assertThat(party.role()).isEqualTo(UserRole.CLIENT);
            assertThat(party.profileId()).isEqualTo(MY_CLIENT_PROFILE);
        }

        @Test
        void coachGetsCoachRole() {
            signedInAs(UserRole.COACH);
            myCoachProfileIs(MY_COACH_PROFILE);

            var party = sessionOwnership.requireOwnParty(MY_COACH_PROFILE);

            assertThat(party.role()).isEqualTo(UserRole.COACH);
            assertThat(party.profileId()).isEqualTo(MY_COACH_PROFILE);
        }

        @Test
        @DisplayName("THE EXPLOIT: a coach cannot approve wearing the client's id")
        void coachCannotApproveAsClient() {
            // The old signature let the caller pass approverRole=CLIENT with the
            // booking's real client id. The role now comes from the session, so
            // this resolves as a COACH and the id no longer matches.
            signedInAs(UserRole.COACH);
            myCoachProfileIs(MY_COACH_PROFILE);

            assertThatThrownBy(() -> sessionOwnership.requireOwnParty(SOMEONE_ELSE))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("a gym manager is not a party to a one-on-one booking")
        void gymManagerRefused() {
            signedInAs(UserRole.GYM_MANAGER);

            assertThatThrownBy(() -> sessionOwnership.requireOwnParty(SOMEONE_ELSE))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("an admin keeps explicit addressing, the same bypass the guard gives")
        void adminPassesThrough() {
            signedInAs(UserRole.ADMIN);

            var party = sessionOwnership.requireOwnParty(SOMEONE_ELSE);

            assertThat(party.profileId()).isEqualTo(SOMEONE_ELSE);
            assertThat(party.role()).isNull();
        }
    }

    @Test
    @DisplayName("an unauthenticated context is refused rather than defaulting to anyone")
    void noAuthenticationRefused() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> sessionOwnership.requireOwnClientProfile(MY_CLIENT_PROFILE))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("a non-AuthenticatedUser principal is refused, not cast blindly")
    void foreignPrincipalRefused() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("just-a-string", null, java.util.List.of()));

        assertThatThrownBy(() -> sessionOwnership.requireOwnClientProfile(MY_CLIENT_PROFILE))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
