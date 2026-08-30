package com.example.fitlink.waitlist.service;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.service.SessionOwnership;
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

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The waitlist offer actions had the weakness the booking actions had, in the
 * one place the fix did not reach.
 *
 * <p>{@code findOwnedEntry} does check ownership, which is why this looked
 * covered: it refuses an entry that does not belong to the {@code
 * clientProfileId} it was handed. But both halves came from the caller, so the
 * check is self-consistency, not authorization. Sending a victim's
 * {@code entryId} together with the victim's {@code clientProfileId} — a
 * matched pair, both readable by anyone who can see the victim's waitlist
 * position — satisfied it exactly.
 *
 * <p>Confirming is the one that hurts: {@code confirmSlotOffer} calls
 * {@code createBooking(clientProfileId, …)} with a payment method, so the
 * request created a real, charged booking in the victim's name. {@code leave}
 * only destroys their queue position.
 *
 * <p>The two <em>join</em> endpoints directly above these were pinned to the
 * session, and the comment there says confirming is pinned "too". It was not.
 *
 * <p>Wired with a real {@link SessionOwnership} over mocked repositories, so
 * these exercise the actual pinning rather than a stub of it. Every refusal
 * also asserts the service was never reached — the point is that no booking
 * was created and no entry cancelled, not merely that an error came back.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WaitlistOfferOwnershipTest {

    private static final Long MY_USER_ID = 7L;
    private static final Long MY_CLIENT_PROFILE = 3L;
    /** Not a secret: it is on every response the victim's own screen renders. */
    private static final Long VICTIM_CLIENT_PROFILE = 4L;
    /** The victim's entry, genuinely owned by VICTIM_CLIENT_PROFILE. */
    private static final Long VICTIM_ENTRY = 88L;
    private static final Long MY_ENTRY = 55L;

    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private CoachProfileRepository coachProfileRepository;
    @Mock private WaitlistServiceImpl service;

    private WaitlistController controller;

    @BeforeEach
    void setUp() {
        controller = new WaitlistController(
                service, new SessionOwnership(clientProfileRepository, coachProfileRepository));
    }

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
        coach.setId(9L);
        when(coachProfileRepository.findByUserId(MY_USER_ID)).thenReturn(Optional.of(coach));
    }

    private static ConfirmSlotOfferRequest slotBody() {
        return new ConfirmSlotOfferRequest(
                "ONLINE", new BigDecimal("250.00"), null, null, null, false, "CARD");
    }

    private static ConfirmClassOfferRequest classBody() {
        return new ConfirmClassOfferRequest(null, "CARD", null);
    }

    // ── confirm-slot: the one that spends the victim's money ────────────────

    @Test
    @DisplayName("confirming my own slot offer reaches the service with my own id")
    void confirmSlotOwnAllowed() {
        signedInAs(UserRole.CLIENT);

        controller.confirmSlotOffer(MY_ENTRY, MY_CLIENT_PROFILE, slotBody());

        verify(service).confirmSlotOffer(eq(MY_ENTRY), eq(MY_CLIENT_PROFILE), any());
    }

    @Test
    @DisplayName("THE EXPLOIT: a matched victim entry + victim profile is refused, and books nothing")
    void confirmSlotForAnotherClientRefused() {
        signedInAs(UserRole.CLIENT);

        assertThatThrownBy(() ->
                controller.confirmSlotOffer(VICTIM_ENTRY, VICTIM_CLIENT_PROFILE, slotBody()))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("omitting the id confirms as the caller rather than failing")
    void confirmSlotWithoutIdUsesSession() {
        signedInAs(UserRole.CLIENT);

        controller.confirmSlotOffer(MY_ENTRY, null, slotBody());

        verify(service).confirmSlotOffer(eq(MY_ENTRY), eq(MY_CLIENT_PROFILE), any());
    }

    // ── confirm-class: same shape, registers and charges ────────────────────

    @Test
    @DisplayName("confirming my own class offer reaches the service with my own id")
    void confirmClassOwnAllowed() {
        signedInAs(UserRole.CLIENT);

        controller.confirmClassOffer(MY_ENTRY, MY_CLIENT_PROFILE, classBody());

        verify(service).confirmClassOffer(eq(MY_ENTRY), eq(MY_CLIENT_PROFILE), any(), any(), any());
    }

    @Test
    @DisplayName("THE EXPLOIT: confirming another client's class offer is refused, and registers nothing")
    void confirmClassForAnotherClientRefused() {
        signedInAs(UserRole.CLIENT);

        assertThatThrownBy(() ->
                controller.confirmClassOffer(VICTIM_ENTRY, VICTIM_CLIENT_PROFILE, classBody()))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(service);
    }

    // ── leave: destroys a queue position rather than money ──────────────────

    @Test
    @DisplayName("leaving my own entry reaches the service with my own id")
    void leaveOwnAllowed() {
        signedInAs(UserRole.CLIENT);

        controller.leave(MY_ENTRY, MY_CLIENT_PROFILE);

        verify(service).leave(MY_ENTRY, MY_CLIENT_PROFILE);
    }

    @Test
    @DisplayName("THE EXPLOIT: cancelling another client's waitlist entry is refused")
    void leaveAnotherClientRefused() {
        signedInAs(UserRole.CLIENT);

        assertThatThrownBy(() -> controller.leave(VICTIM_ENTRY, VICTIM_CLIENT_PROFILE))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(service, never()).leave(anyLong(), anyLong());
    }

    // ── role ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("a coach cannot confirm a client's offer even naming their own profile")
    void coachCannotConfirm() {
        signedInAs(UserRole.COACH);

        assertThatThrownBy(() ->
                controller.confirmSlotOffer(MY_ENTRY, MY_CLIENT_PROFILE, slotBody()))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("a gym manager cannot leave a client's waitlist entry")
    void gymCannotLeave() {
        signedInAs(UserRole.GYM_MANAGER);

        assertThatThrownBy(() -> controller.leave(MY_ENTRY, MY_CLIENT_PROFILE))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(service);
    }
}
