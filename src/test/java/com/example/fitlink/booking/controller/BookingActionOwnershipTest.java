package com.example.fitlink.booking.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.service.SessionOwnership;
import com.example.fitlink.booking.dto.BookingDtos.CompleteBookingRequest;
import com.example.fitlink.booking.dto.BookingDtos.SaveSessionNoteRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The booking actions carry the same weakness the reschedule endpoints had:
 * the service checks the passed coach id against the booking, but both halves
 * came from the caller, so the booking's <em>client</em> satisfied the check by
 * passing the coach id printed on the booking they are already looking at.
 *
 * <p>OwnershipGuard does not help — it pins {@code bookingId}, and the client
 * legitimately owns that. The population this excludes is the other party to
 * the booking, which is the population that matters here.
 *
 * <p>Wired with a real {@link SessionOwnership} over mocked repositories, so
 * these exercise the actual pinning rather than a stub of it. Each refusal also
 * asserts the service was never reached: the point is that nothing was
 * cancelled, completed or written, not merely that an error came back.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BookingActionOwnershipTest {

    private static final Long BOOKING = 55L;
    private static final Long MY_USER_ID = 7L;
    private static final Long THE_CLIENT_PROFILE = 3L;
    /** Not a secret: the client can read it off the booking response. */
    private static final Long THE_COACH_PROFILE = 9L;

    @Mock private BookingService bookingService;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private CoachProfileRepository coachProfileRepository;

    private BookingController controller;

    @BeforeEach
    void setUp() {
        controller = new BookingController(
                bookingService, new SessionOwnership(clientProfileRepository, coachProfileRepository));
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void signedInAs(UserRole role) {
        var principal = new AuthenticatedUser(MY_USER_ID, "me@example.com", role, 1L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, java.util.List.of()));
    }

    private void signedInAsTheClient() {
        signedInAs(UserRole.CLIENT);
        ClientProfile profile = new ClientProfile();
        profile.setId(THE_CLIENT_PROFILE);
        when(clientProfileRepository.findByUserId(MY_USER_ID)).thenReturn(Optional.of(profile));
    }

    private void signedInAsTheCoach() {
        signedInAs(UserRole.COACH);
        CoachProfile profile = new CoachProfile();
        profile.setId(THE_COACH_PROFILE);
        when(coachProfileRepository.findByUserId(MY_USER_ID)).thenReturn(Optional.of(profile));
    }

    @Test
    @DisplayName("THE EXPLOIT: the client cannot coach-cancel their own booking")
    void clientCannotCoachCancel() {
        // Worth more to the client than their own cancel path: a coach
        // cancellation refunds in full regardless of notice, charges the coach a
        // flat fee, and adds a strike toward the coach's admin-review flag.
        signedInAsTheClient();

        assertThatThrownBy(() -> controller.coachCancel(BOOKING, THE_COACH_PROFILE))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(bookingService);
    }

    @Test
    @DisplayName("the coach cancelling their own booking still works")
    void coachCanCoachCancel() {
        signedInAsTheCoach();

        controller.coachCancel(BOOKING, THE_COACH_PROFILE);

        verify(bookingService).coachCancelBooking(BOOKING, THE_COACH_PROFILE);
    }

    @Test
    @DisplayName("omitting the id acts as the session's own coach rather than failing")
    void absentIdResolvesToTheSessionCoach() {
        signedInAsTheCoach();

        controller.coachCancel(BOOKING, null);

        verify(bookingService).coachCancelBooking(BOOKING, THE_COACH_PROFILE);
    }

    @Test
    @DisplayName("THE EXPLOIT: the client cannot complete the session themselves")
    void clientCannotComplete() {
        // Completion is not neutral — it consumes a package credit and can
        // charge the coach for a missing online plan.
        signedInAsTheClient();

        assertThatThrownBy(() -> controller.complete(BOOKING, null))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(bookingService);
    }

    @Test
    @DisplayName("a coach cannot stamp a manual completion as SYSTEM")
    void completedByFromTheBodyIsIgnored() {
        // The audit trail is the point: "SYSTEM" means the auto-completion
        // sweep ran, and a caller must not be able to forge that.
        signedInAsTheCoach();

        controller.complete(BOOKING, new CompleteBookingRequest("SYSTEM"));

        verify(bookingService).completeBookingAsCoach(BOOKING, THE_COACH_PROFILE);
        verify(bookingService, never()).completeBooking(anyLong(), anyString());
    }

    @Test
    @DisplayName("THE EXPLOIT: the client cannot read the coach's private note about them")
    void clientCannotReadSessionNote() {
        signedInAsTheClient();

        assertThatThrownBy(() -> controller.getSessionNote(BOOKING, THE_COACH_PROFILE))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(bookingService);
    }

    @Test
    @DisplayName("THE EXPLOIT: the client cannot overwrite the coach's private note")
    void clientCannotWriteSessionNote() {
        signedInAsTheClient();

        assertThatThrownBy(() -> controller.saveSessionNote(
                BOOKING, THE_COACH_PROFILE, new SaveSessionNoteRequest("rewritten")))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(bookingService);
    }

    @Test
    @DisplayName("a gym manager is not a party to a one-on-one booking either")
    void gymManagerRefused() {
        signedInAs(UserRole.GYM_MANAGER);

        assertThatThrownBy(() -> controller.coachCancel(BOOKING, THE_COACH_PROFILE))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(bookingService);
    }

    @Test
    @DisplayName("an admin keeps the explicit-addressing bypass the guard gives them")
    void adminPassesThrough() {
        signedInAs(UserRole.ADMIN);

        controller.coachCancel(BOOKING, THE_COACH_PROFILE);
        controller.complete(BOOKING, null);

        verify(bookingService).coachCancelBooking(BOOKING, THE_COACH_PROFILE);
        // No coach profile to act as, so completion falls back to the plain
        // path rather than being checked against a coach the admin isn't —
        // and is stamped as the admin's, not passed off as the coach's.
        verify(bookingService).completeBooking(BOOKING, "ADMIN");
        verify(bookingService, never()).completeBookingAsCoach(anyLong(), any());
    }

    @Test
    @DisplayName("an unauthenticated call is refused rather than defaulting to anyone")
    void unauthenticatedRefused() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> controller.complete(BOOKING, null))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(bookingService);
    }

    @Test
    @DisplayName("a coach cannot act as a different coach by passing their id")
    void coachCannotImpersonateAnotherCoach() {
        signedInAsTheCoach();

        Long anotherCoach = 404L;
        assertThatThrownBy(() -> controller.coachCancel(BOOKING, anotherCoach))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(bookingService);
    }
}
