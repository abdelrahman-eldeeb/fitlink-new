package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.user.dto.GoogleAuthDtos.GoogleSignInOutcome;
import com.example.fitlink.user.dto.GoogleAuthDtos.GoogleSignInResponse;
import com.example.fitlink.user.model.OAuthAccount;
import com.example.fitlink.user.model.OAuthProvider;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.user.repository.OAuthAccountRepository;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.user.service.GoogleTokenVerifier.GoogleIdentity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * The account-linking rules, exercised without Spring or a database —
 * which is the point of keeping them in a service rather than inlined in
 * the controller.
 *
 * The cases that matter most here are the ones that must NOT happen:
 * no silent merge onto an existing email, no link on a wrong password,
 * no trusting an unverified address.
 */
@ExtendWith(MockitoExtension.class)
class GoogleAuthServiceImplTest {

    private static final String TOKEN = "a.google.id.token";
    private static final String SUB = "112233445566778899";
    private static final String EMAIL = "someone@gmail.com";

    @Mock private GoogleTokenVerifier googleTokenVerifier;
    @Mock private OAuthAccountRepository oauthAccountRepository;
    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;

    @InjectMocks private GoogleAuthServiceImpl service;

    private User existingUser;

    @BeforeEach
    void setUp() {
        existingUser = User.builder()
                .id(7L)
                .email(EMAIL)
                .fullName("Some One")
                .role(UserRole.CLIENT)
                .status(UserStatus.ACTIVE)
                .autoSuspended(false)
                .reportCount(0)
                .build();
    }

    private void googleReturns(boolean emailVerified) {
        when(googleTokenVerifier.verify(TOKEN)).thenReturn(new GoogleIdentity(
                SUB, EMAIL, emailVerified, "Some One", "https://pic"));
    }

    // ── signIn ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("already-linked identity signs straight in")
    void signIn_linked_returnsSuccess() {
        googleReturns(true);
        when(oauthAccountRepository.findByProviderAndProviderUserId(OAuthProvider.GOOGLE, SUB))
                .thenReturn(Optional.of(OAuthAccount.builder().user(existingUser).build()));

        GoogleSignInResponse result = service.signIn(TOKEN);

        assertThat(result.outcome()).isEqualTo(GoogleSignInOutcome.SUCCESS);
        assertThat(result.user().id()).isEqualTo(7L);
        // The linked path must not care about the email at all — a user who
        // changed their Gmail address still lands on their own account.
        verify(userRepository, never()).findByEmail(any());
    }

    @Test
    @DisplayName("an existing account with the same email is NOT merged silently")
    void signIn_emailMatches_requiresLinkAndWritesNothing() {
        googleReturns(true);
        when(oauthAccountRepository.findByProviderAndProviderUserId(OAuthProvider.GOOGLE, SUB))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existingUser));

        GoogleSignInResponse result = service.signIn(TOKEN);

        assertThat(result.outcome()).isEqualTo(GoogleSignInOutcome.LINK_REQUIRED);
        assertThat(result.email()).isEqualTo(EMAIL);
        assertThat(result.user()).isNull();
        // The whole point: no identity row, and no session, without proof
        // of ownership of the existing account.
        verify(oauthAccountRepository, never()).save(any());
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("an unknown identity is sent to registration, not inserted")
    void signIn_unknown_returnsRegistrationRequired() {
        googleReturns(true);
        when(oauthAccountRepository.findByProviderAndProviderUserId(OAuthProvider.GOOGLE, SUB))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        GoogleSignInResponse result = service.signIn(TOKEN);

        assertThat(result.outcome()).isEqualTo(GoogleSignInOutcome.REGISTRATION_REQUIRED);
        assertThat(result.profile().email()).isEqualTo(EMAIL);
        assertThat(result.profile().fullName()).isEqualTo("Some One");
        // users.role is NOT NULL and role-specific data is mandatory, so no
        // account can be created from the token alone.
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("an unverified Google email is refused before any lookup by email")
    void signIn_unverifiedEmail_rejected() {
        googleReturns(false);
        when(oauthAccountRepository.findByProviderAndProviderUserId(OAuthProvider.GOOGLE, SUB))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.signIn(TOKEN))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not verified");

        // Accepting it would let someone who registered a Google account
        // against an address they don't own claim the matching FitLink one.
        verify(userRepository, never()).findByEmail(any());
    }

    // ── linkToExistingAccount ─────────────────────────────────────────────────

    @Test
    @DisplayName("correct password links the identity to the existing account")
    void link_correctPassword_savesIdentity() {
        googleReturns(true);
        existingUser.setPasswordHash("$2a$hash");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("right", "$2a$hash")).thenReturn(true);
        when(oauthAccountRepository.findByUserIdAndProvider(7L, OAuthProvider.GOOGLE))
                .thenReturn(Optional.empty());
        when(oauthAccountRepository.findByProviderAndProviderUserId(OAuthProvider.GOOGLE, SUB))
                .thenReturn(Optional.empty());

        service.linkToExistingAccount(TOKEN, "right");

        ArgumentCaptor<OAuthAccount> saved = ArgumentCaptor.forClass(OAuthAccount.class);
        verify(oauthAccountRepository).save(saved.capture());
        assertThat(saved.getValue().getProviderUserId()).isEqualTo(SUB);
        assertThat(saved.getValue().getUser()).isSameAs(existingUser);
        // Legacy column kept in step while POST /api/auth/login still reads it.
        assertThat(existingUser.getGoogleId()).isEqualTo(SUB);
    }

    @Test
    @DisplayName("wrong password links nothing")
    void link_wrongPassword_rejected() {
        googleReturns(true);
        existingUser.setPasswordHash("$2a$hash");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("wrong", "$2a$hash")).thenReturn(false);

        assertThatThrownBy(() -> service.linkToExistingAccount(TOKEN, "wrong"))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Incorrect email or password.");

        verify(oauthAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("a Google-only account says so instead of failing generically")
    void link_noPasswordOnAccount_explains() {
        googleReturns(true);
        existingUser.setPasswordHash(null);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existingUser));

        assertThatThrownBy(() -> service.linkToExistingAccount(TOKEN, "anything"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("signs in with Google");

        verify(oauthAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("one Google account cannot be linked to a second FitLink account")
    void link_subAlreadyOnAnotherUser_rejected() {
        googleReturns(true);
        existingUser.setPasswordHash("$2a$hash");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("right", "$2a$hash")).thenReturn(true);
        when(oauthAccountRepository.findByUserIdAndProvider(7L, OAuthProvider.GOOGLE))
                .thenReturn(Optional.empty());
        when(oauthAccountRepository.findByProviderAndProviderUserId(OAuthProvider.GOOGLE, SUB))
                .thenReturn(Optional.of(OAuthAccount.builder()
                        .user(User.builder().id(99L).build()).build()));

        assertThatThrownBy(() -> service.linkToExistingAccount(TOKEN, "right"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already linked to another");

        verify(oauthAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("linking twice is refused rather than duplicated")
    void link_alreadyLinked_rejected() {
        googleReturns(true);
        existingUser.setPasswordHash("$2a$hash");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("right", "$2a$hash")).thenReturn(true);
        when(oauthAccountRepository.findByUserIdAndProvider(7L, OAuthProvider.GOOGLE))
                .thenReturn(Optional.of(OAuthAccount.builder().user(existingUser).build()));

        assertThatThrownBy(() -> service.linkToExistingAccount(TOKEN, "right"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already linked to this FitLink account");

        verify(oauthAccountRepository, never()).save(any());
    }
}
