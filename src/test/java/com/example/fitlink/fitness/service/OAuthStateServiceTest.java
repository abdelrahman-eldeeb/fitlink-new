package com.example.fitlink.fitness.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.model.OAuthState;
import com.example.fitlink.fitness.repository.OAuthStateRepository;
import com.example.fitlink.user.model.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * The rejection branches of state validation. Each is a distinct way a
 * callback can be illegitimate, and every one of them must refuse.
 *
 * Note what these do NOT cover: that consume() commits in its own
 * transaction. That is a Spring propagation behaviour, invisible to a
 * mocked repository, and it was verified against the running app —
 * see the REQUIRES_NEW comment on the method for what it prevents.
 */
@ExtendWith(MockitoExtension.class)
class OAuthStateServiceTest {

    @Mock private OAuthStateRepository stateRepository;
    @InjectMocks private OAuthStateService service;

    private static String sha256Hex(String v) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(v.getBytes(StandardCharsets.UTF_8)));
    }

    private OAuthState row(LocalDateTime expiresAt, LocalDateTime usedAt,
                           FitnessProviderType provider) {
        return OAuthState.builder()
                .user(User.builder().id(42L).build())
                .provider(provider)
                .expiresAt(expiresAt)
                .usedAt(usedAt)
                .build();
    }

    @Test
    @DisplayName("issues a state and stores only its hash")
    void issueStoresHashNotValue() {
        User user = User.builder().id(42L).build();

        String state = service.issue(user, FitnessProviderType.STRAVA);

        ArgumentCaptor<OAuthState> saved = ArgumentCaptor.forClass(OAuthState.class);
        verify(stateRepository).save(saved.capture());
        // The raw value must never be what lands in the table.
        assertThat(saved.getValue().getStateHash()).isNotEqualTo(state);
        assertThat(saved.getValue().getStateHash()).hasSize(64);
        assertThat(saved.getValue().getExpiresAt()).isAfter(LocalDateTime.now());
        // URL-safe: this travels as a query parameter.
        assertThat(state).doesNotContain("+", "/", "=");
    }

    @Test
    @DisplayName("two issued states are never the same")
    void statesAreUnpredictable() {
        User user = User.builder().id(42L).build();
        assertThat(service.issue(user, FitnessProviderType.STRAVA))
                .isNotEqualTo(service.issue(user, FitnessProviderType.STRAVA));
    }

    @Test
    @DisplayName("a valid state resolves to its user and is marked used")
    void consumeMarksUsed() throws Exception {
        String state = "valid-state";
        when(stateRepository.findByStateHash(sha256Hex(state)))
                .thenReturn(Optional.of(row(LocalDateTime.now().plusMinutes(5), null,
                        FitnessProviderType.STRAVA)));

        Long userId = service.consume(state, FitnessProviderType.STRAVA);

        assertThat(userId).isEqualTo(42L);
        ArgumentCaptor<OAuthState> saved = ArgumentCaptor.forClass(OAuthState.class);
        verify(stateRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUsedAt()).isNotNull();
    }

    @Test
    @DisplayName("a replayed state is refused")
    void replayRefused() throws Exception {
        String state = "already-spent";
        when(stateRepository.findByStateHash(sha256Hex(state)))
                .thenReturn(Optional.of(row(LocalDateTime.now().plusMinutes(5),
                        LocalDateTime.now().minusMinutes(1), FitnessProviderType.STRAVA)));

        assertThatThrownBy(() -> service.consume(state, FitnessProviderType.STRAVA))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already been used");

        verify(stateRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("an expired state is refused")
    void expiredRefused() throws Exception {
        String state = "stale";
        when(stateRepository.findByStateHash(sha256Hex(state)))
                .thenReturn(Optional.of(row(LocalDateTime.now().minusMinutes(1), null,
                        FitnessProviderType.STRAVA)));

        assertThatThrownBy(() -> service.consume(state, FitnessProviderType.STRAVA))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("expired");
    }

    @Test
    @DisplayName("a state minted for one provider cannot be redeemed at another")
    void crossProviderRefused() throws Exception {
        String state = "strava-state";
        when(stateRepository.findByStateHash(sha256Hex(state)))
                .thenReturn(Optional.of(row(LocalDateTime.now().plusMinutes(5), null,
                        FitnessProviderType.STRAVA)));

        assertThatThrownBy(() -> service.consume(state, FitnessProviderType.FITBIT))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("does not match this provider");
    }

    @Test
    @DisplayName("a fabricated or blank state is refused")
    void unknownRefused() throws Exception {
        when(stateRepository.findByStateHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.consume("made-up", FitnessProviderType.STRAVA))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("no longer valid");

        assertThatThrownBy(() -> service.consume(null, FitnessProviderType.STRAVA))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.consume("  ", FitnessProviderType.STRAVA))
                .isInstanceOf(ConflictException.class);
    }
}
