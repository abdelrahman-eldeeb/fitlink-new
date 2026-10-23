package com.example.fitlink.user.reset;

import com.example.fitlink.auth.service.AuthSessionService;
import com.example.fitlink.common.exception.ServiceUnavailableException;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * /api/auth/forgot-password is <b>public</b>. Before this, it answered with the
 * reset token in the body, so naming an email address was enough to take the
 * account — ask for the token, post it to /reset-password. These pin the two
 * properties that stop that: the token never leaves the server unless a
 * developer has explicitly switched it on, and the response is identical
 * whether or not the address is registered.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PasswordResetExposureTest {

    private static final String KNOWN = "real@example.com";
    private static final String UNKNOWN = "nobody@example.com";

    @Mock private AuthSessionService authSessionService;
    @Mock private PasswordResetTokenRepository tokenRepository;
    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private PasswordResetDelivery delivery;

    private PasswordResetService service;

    @BeforeEach
    void setUp() {
        service = new PasswordResetService(
                authSessionService, tokenRepository, userRepository, passwordEncoder, delivery);
        ReflectionTestUtils.setField(service, "frontendBaseUrl", "http://localhost:5173");

        User user = new User();
        user.setId(42L);
        user.setEmail(KNOWN);
        when(userRepository.findByEmail(KNOWN)).thenReturn(Optional.of(user));
        when(userRepository.findByEmail(UNKNOWN)).thenReturn(Optional.empty());
    }

    private void exposeToken(boolean on) {
        ReflectionTestUtils.setField(service, "exposeTokenInResponse", on);
    }

    private void deliveryConfigured(boolean on) {
        when(delivery.isConfigured()).thenReturn(on);
    }

    @Nested
    @DisplayName("with no delivery channel and the dev flag off — the deployed default")
    class Inert {

        @BeforeEach
        void arrange() {
            deliveryConfigured(false);
            exposeToken(false);
        }

        @Test
        @DisplayName("refuses rather than claiming an email is on its way")
        void refuses() {
            assertThatThrownBy(() -> service.requestReset(KNOWN))
                    .isInstanceOf(ServiceUnavailableException.class);
        }

        @Test
        @DisplayName("mints no token, so no outstanding reset link is invalidated")
        void mintsNothing() {
            assertThatThrownBy(() -> service.requestReset(KNOWN))
                    .isInstanceOf(ServiceUnavailableException.class);

            verifyNoInteractions(tokenRepository);
        }

        @Test
        @DisplayName("refuses identically for an address that does not exist")
        void refusalLeaksNothing() {
            // Same exception, same message, so the refusal is not itself an
            // oracle for which addresses are registered.
            assertThatThrownBy(() -> service.requestReset(UNKNOWN))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasMessage("Password reset is unavailable. Please contact support.");
        }
    }

    @Nested
    @DisplayName("with a real delivery channel configured")
    class Delivering {

        @BeforeEach
        void arrange() {
            deliveryConfigured(true);
            exposeToken(false);
        }

        @Test
        @DisplayName("THE FIX: the token is delivered, never returned to the caller")
        void tokenNeverInTheResponse() {
            var response = service.requestReset(KNOWN);

            assertThat(response.resetToken()).isNull();
            verify(delivery).deliver(any(), any(), any());
        }

        @Test
        @DisplayName("a registered and an unregistered address are indistinguishable")
        void noEnumerationOracle() {
            var known = service.requestReset(KNOWN);
            var unknown = service.requestReset(UNKNOWN);

            // Both halves matter: the old code differed in the message AND in
            // whether the token field was populated.
            assertThat(known.message()).isEqualTo(unknown.message());
            assertThat(known.resetToken()).isNull();
            assertThat(unknown.resetToken()).isNull();
        }

        @Test
        @DisplayName("an unknown address mints nothing and delivers nothing")
        void unknownAddressIsANoOp() {
            service.requestReset(UNKNOWN);

            verify(tokenRepository, never()).invalidateAllForUser(anyLong());
            verify(tokenRepository, never()).save(any());
            verify(delivery, never()).deliver(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("with the local-development flag switched on")
    class DevExposure {

        @BeforeEach
        void arrange() {
            deliveryConfigured(false);
            exposeToken(true);
        }

        @Test
        @DisplayName("returns the token, so the flow stays testable without SMTP")
        void returnsTheToken() {
            var response = service.requestReset(KNOWN);

            assertThat(response.resetToken()).isNotBlank();
        }

        @Test
        @DisplayName("still says the same thing, so the dev shape cannot become the deployed one")
        void messageStaysGeneric() {
            var known = service.requestReset(KNOWN);
            var unknown = service.requestReset(UNKNOWN);

            assertThat(known.message()).isEqualTo(unknown.message());
            // The token field is the only difference, and only for a real
            // account — an unknown address still yields nothing.
            assertThat(unknown.resetToken()).isNull();
        }
    }

    @Test
    @DisplayName("SA-14: the table holds only a hash of the reset token, and the raw token still resets")
    void storesOnlyAHash() {
        deliveryConfigured(false);
        exposeToken(true);
        var saved = org.mockito.ArgumentCaptor.forClass(PasswordResetToken.class);
        when(tokenRepository.save(saved.capture())).thenAnswer(inv -> inv.getArgument(0));

        String raw = service.requestReset(KNOWN).resetToken();
        String stored = saved.getValue().getToken();
        assertThat(stored).isNotEqualTo(raw).hasSize(64).matches("[0-9a-f]{64}");

        PasswordResetToken row = saved.getValue();
        row.setExpiresAt(java.time.LocalDateTime.now().plusMinutes(30));
        when(tokenRepository.findByTokenAndUsedFalse(stored)).thenReturn(Optional.of(row));
        when(passwordEncoder.encode(any())).thenReturn("hashed");
        service.resetPassword(raw, "New-Passw0rd!");
        verify(authSessionService).revokeAllForUser(anyLong(), any());

        // The stored value itself is not a working token.
        when(tokenRepository.findByTokenAndUsedFalse(org.mockito.ArgumentMatchers.argThat(v -> !v.equals(stored))))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.resetPassword(stored, "New-Passw0rd!"))
                .isInstanceOf(com.example.fitlink.common.exception.ConflictException.class);
    }
}
