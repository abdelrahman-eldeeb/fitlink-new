package com.example.fitlink.fitness.service;

import com.example.fitlink.common.crypto.TokenCipher;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.fitness.dto.FitnessDtos.ActivityResponse;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.provider.ActivityFitnessProvider;
import com.example.fitlink.fitness.provider.FitnessProvider;
import com.example.fitlink.fitness.repository.FitnessConnectionRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What My Runs is allowed to show, and what it must refuse to guess.
 *
 * <h2>Why this exists (HANDOFF §0.2c 1)</h2>
 * {@code ActivityFitnessProvider.fetchActivities} was written months before
 * anything called it — the provider even documented itself as "feeding the
 * client's My Runs" — and there was no service method, no endpoint and no
 * screen. This is the service half of closing that.
 *
 * <h2>The assertions that matter are the refusals</h2>
 * Three situations are not "no runs": the account was never connected, the
 * grant was revoked, and the provider is not configured on this server. An
 * empty list expresses none of them, and each has a different next step for the
 * user — connect, reconnect, nothing. So each must throw rather than return
 * nothing, and that is what the first three tests pin.
 *
 * <p><b>Verified able to fail.</b> Returning {@code List.of()} instead of
 * throwing in the not-connected branch fails {@code unconnectedAccountIsRefused};
 * dropping the {@code sorted(...)} in {@code listActivities} fails
 * {@code newestRunComesFirst}. Both were done once.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MyRunsActivityTest {

    @Mock private FitnessConnectionRepository connectionRepository;
    @Mock private UserRepository userRepository;
    @Mock private OAuthStateService oauthStateService;
    @Mock private TokenCipher tokenCipher;

    private ActivityFitnessProvider strava;
    private FitnessConnectionServiceImpl service;

    @BeforeEach
    void setUp() {
        strava = mock(ActivityFitnessProvider.class);
        when(strava.getType()).thenReturn(FitnessProviderType.STRAVA);
        when(strava.isConfigured()).thenReturn(true);
        service = new FitnessConnectionServiceImpl(connectionRepository, userRepository,
                oauthStateService, tokenCipher, List.of(strava));
    }

    private FitnessConnection connection(boolean needsReauth) {
        User user = User.builder().id(7L).build();
        return FitnessConnection.builder()
                .user(user)
                .provider(FitnessProviderType.STRAVA)
                .accessTokenEncrypted("enc")
                .refreshTokenEncrypted("enc-refresh")
                // Comfortably in the future, so freshAccessToken does not
                // refresh and this test stays about activities.
                .tokenExpiresAt(LocalDateTime.now().plusHours(6))
                .needsReauth(needsReauth)
                .build();
    }

    private List<ActivityResponse> list() {
        return service.listActivities(7L, FitnessProviderType.STRAVA, LocalDate.now().minusDays(30));
    }

    @Test
    @DisplayName("an account that never connected is told to connect, not shown an empty week")
    void unconnectedAccountIsRefused() {
        when(connectionRepository.findByUserIdAndProvider(7L, FitnessProviderType.STRAVA))
                .thenReturn(Optional.empty());

        assertThatThrownBy(this::list)
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Connect");
    }

    @Test
    @DisplayName("a revoked grant asks for a reconnect rather than failing silently")
    void revokedGrantIsRefused() {
        when(connectionRepository.findByUserIdAndProvider(7L, FitnessProviderType.STRAVA))
                .thenReturn(Optional.of(connection(true)));

        assertThatThrownBy(this::list)
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("reconnect");
    }

    @Test
    @DisplayName("a provider this server has no credentials for is refused before any lookup")
    void unconfiguredProviderIsRefused() {
        when(strava.isConfigured()).thenReturn(false);

        assertThatThrownBy(this::list)
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not available");
    }

    @Test
    @DisplayName("runs come back newest first, whatever order the provider sent them")
    void newestRunComesFirst() {
        when(connectionRepository.findByUserIdAndProvider(7L, FitnessProviderType.STRAVA))
                .thenReturn(Optional.of(connection(false)));
        when(tokenCipher.decrypt("enc")).thenReturn("plain-token");
        when(strava.fetchActivities(any(), any())).thenReturn(List.of(
                activity("older", LocalDateTime.now().minusDays(5)),
                activity("newest", LocalDateTime.now().minusHours(2)),
                activity("middle", LocalDateTime.now().minusDays(1))));

        assertThat(list()).extracting(ActivityResponse::name)
                .containsExactly("newest", "middle", "older");
    }

    @Test
    @DisplayName("a run the watch recorded nothing for still appears, with nulls rather than zeros")
    void partialActivityIsNotDroppedOrZeroFilled() {
        when(connectionRepository.findByUserIdAndProvider(7L, FitnessProviderType.STRAVA))
                .thenReturn(Optional.of(connection(false)));
        when(tokenCipher.decrypt("enc")).thenReturn("plain-token");
        when(strava.fetchActivities(any(), any())).thenReturn(List.of(
                new ActivityFitnessProvider.ProviderActivity(
                        "1", "Treadmill", "Run", LocalDateTime.now(), 1800, 5000.0,
                        null, null)));

        // A null heart rate means "not measured". Rendering it as 0 bpm would
        // be a reading, and a wrong one — so the mapper must not fill it in.
        assertThat(list()).singleElement()
                .satisfies(a -> {
                    assertThat(a.averageHeartRate()).isNull();
                    assertThat(a.elevationGainMeters()).isNull();
                    assertThat(a.distanceMeters()).isEqualTo(5000.0);
                });
    }

    private static ActivityFitnessProvider.ProviderActivity activity(String name, LocalDateTime at) {
        return new ActivityFitnessProvider.ProviderActivity(
                name, name, "Run", at, 1800, 5000.0, 20.0, 150.0);
    }
}
