package com.example.fitlink.it;

import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.model.OAuthState;
import com.example.fitlink.fitness.repository.OAuthStateRepository;
import com.example.fitlink.fitness.service.OAuthStateService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.ClientProfileRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * `oauth_states` stops growing forever, without losing the answer to "what
 * happened to my connect?".
 *
 * <h2>The defect (HANDOFF §0.2c 3)</h2>
 * `OAuthStateRepository.deleteExpiredBefore` existed, was correct, and was dead
 * — nothing anywhere called it, so the table gained a row per connect attempt
 * and never lost one. `OAuthStateSweeper` is what was missing.
 *
 * <h2>Why the interesting case is the one that is NOT deleted</h2>
 * Purging at the expiry boundary would be the obvious implementation and would
 * be wrong. `OAuthStateService.consume` looks a state up by hash without
 * filtering on `expiresAt` or `usedAt`, deliberately, so it can tell an expired
 * state from a replayed one from a fabricated one — three different answers when
 * somebody reports a connect that failed. Delete the row the moment it expires
 * and every timed-out connect reports as a state that never existed: the less
 * useful answer, and the more alarming one. So the second assertion below —
 * that a state expired eleven minutes ago is still there — is the one that
 * would catch a future "simplification" of the cutoff.
 *
 * <p><b>Verified able to fail.</b> Changing `purgeExpired` to pass
 * `LocalDateTime.now()` instead of `now().minusHours(retentionHours)` deletes
 * the recently-expired state and fails `recentlyExpiredStateSurvives`; making it
 * a no-op fails `longExpiredStateIsPurged`. Both were done once.
 */
class OAuthStatePurgeIT extends IntegrationTestBase {

    private static final int RETENTION_HOURS = 24;

    @Autowired private OAuthStateService oAuthStateService;
    @Autowired private OAuthStateRepository stateRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;

    @Test
    @DisplayName("a state that expired long ago is deleted")
    void longExpiredStateIsPurged() {
        User user = someUser();
        state(user, "long-expired", LocalDateTime.now().minusDays(3));

        int removed = oAuthStateService.purgeExpired(RETENTION_HOURS);

        assertThat(removed).isEqualTo(1);
        assertThat(stateRepository.findByStateHash("long-expired")).isEmpty();
    }

    @Test
    @DisplayName("a state that expired minutes ago survives, so 'it timed out' is still answerable")
    void recentlyExpiredStateSurvives() {
        User user = someUser();
        state(user, "just-expired", LocalDateTime.now().minusMinutes(11));

        int removed = oAuthStateService.purgeExpired(RETENTION_HOURS);

        assertThat(removed).isZero();
        assertThat(stateRepository.findByStateHash("just-expired"))
                .as("consume() must still be able to say 'expired' rather than 'never existed'")
                .isPresent();
    }

    @Test
    @DisplayName("a live state is never touched")
    void liveStateSurvives() {
        User user = someUser();
        state(user, "live", LocalDateTime.now().plusMinutes(10));

        assertThat(oAuthStateService.purgeExpired(RETENTION_HOURS)).isZero();
        assertThat(stateRepository.findByStateHash("live")).isPresent();
    }

    private User someUser() {
        return clientProfileRepository.findById(fixtures.client()).orElseThrow().getUser();
    }

    private void state(User user, String hash, LocalDateTime expiresAt) {
        stateRepository.save(OAuthState.builder()
                .stateHash(hash)
                .user(user)
                .provider(FitnessProviderType.STRAVA)
                .expiresAt(expiresAt)
                .createdAt(LocalDateTime.now())
                .build());
    }
}
