package com.example.fitlink.fitness.provider;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.fitness.model.FitnessProviderKind;
import com.example.fitlink.fitness.model.FitnessProviderType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The parts of the Strava provider that can be wrong without any network
 * call: the authorization URL it sends users to, and the translation of
 * Strava's token JSON into our shape.
 *
 * Both are exactly where a provider integration usually breaks, and
 * neither needs Strava to be reachable to check.
 */
class StravaProviderTest {

    private static final String BACKEND = "http://localhost:8080";

    private StravaProvider configured() {
        return new StravaProvider(RestClient.builder().build(), "12345", "secret", BACKEND);
    }

    @Test
    @DisplayName("is an ACTIVITY provider — feeds My Runs, not My Health")
    void isActivityKind() {
        assertThat(configured().getType()).isEqualTo(FitnessProviderType.STRAVA);
        assertThat(FitnessProviderType.STRAVA.getKind()).isEqualTo(FitnessProviderKind.ACTIVITY);
        assertThat(configured()).isInstanceOf(ActivityFitnessProvider.class);
    }

    @Test
    @DisplayName("blank credentials mean unavailable, not a broken redirect")
    void unconfiguredIsReported() {
        StravaProvider blank = new StravaProvider(RestClient.builder().build(), "", "", BACKEND);
        assertThat(blank.isConfigured()).isFalse();
        assertThatThrownBy(() -> blank.buildAuthorizationUrl("state123"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not available");
    }

    @Test
    @DisplayName("authorization URL carries state and a properly encoded redirect_uri")
    void authorizationUrlIsWellFormed() {
        // A state with base64url characters, as OAuthStateService issues.
        String url = configured().buildAuthorizationUrl("abc-_123");

        assertThat(url).startsWith("https://www.strava.com/oauth/authorize");
        assertThat(url).contains("client_id=12345");
        assertThat(url).contains("response_type=code");
        assertThat(url).contains("state=abc-_123");
        // The redirect_uri must be percent-encoded — this is what the old
        // build(true) got wrong, emitting "://" and "/" raw.
        assertThat(url).contains("redirect_uri=http%3A%2F%2Flocalhost%3A8080%2Fapi%2Ffitness%2Fstrava%2Fcallback");
        // Strava's scope syntax is comma-separated, not the OAuth2-standard
        // space; the comma encodes to %2C.
        assertThat(url).contains("scope=read%2Cactivity%3Aread_all");
    }

    @Test
    @DisplayName("initial exchange picks up the nested athlete id and absolute expiry")
    void mapsInitialTokenExchange() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("access_token", "at-1");
        body.put("refresh_token", "rt-1");
        // Strava sends absolute unix seconds, NOT expires_in.
        body.put("expires_at", 1_800_000_000L);
        body.put("scope", "read,activity:read_all");
        body.put("athlete", Map.of("id", 987654L, "username", "someone"));

        ProviderTokens tokens = configured().mapTokenResponse(body);

        assertThat(tokens.accessToken()).isEqualTo("at-1");
        assertThat(tokens.refreshToken()).isEqualTo("rt-1");
        assertThat(tokens.providerUserId()).isEqualTo("987654");
        assertThat(tokens.scopes()).isEqualTo("read,activity:read_all");
        assertThat(tokens.expiresAt()).isNotNull();
    }

    @Test
    @DisplayName("a refresh response has no athlete block and must not blow up")
    void mapsRefreshWithoutAthlete() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("access_token", "at-2");
        body.put("refresh_token", "rt-2");
        body.put("expires_at", 1_800_000_000L);
        // No "athlete" key at all — Strava omits it on refresh. Reading it
        // as a cast rather than an instanceof check would throw here, and
        // every token refresh would fail once the first one expired.
        ProviderTokens tokens = configured().mapTokenResponse(body);

        assertThat(tokens.accessToken()).isEqualTo("at-2");
        assertThat(tokens.providerUserId()).isNull();
    }
}
