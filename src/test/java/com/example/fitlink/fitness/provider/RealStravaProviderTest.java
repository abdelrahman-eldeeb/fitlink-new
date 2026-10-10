package com.example.fitlink.fitness.provider;

import com.example.fitlink.common.exception.ConflictException;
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
class RealStravaProviderTest {

    private static final String BACKEND = "http://localhost:8080";

    private RealStravaProvider configured() {
        return new RealStravaProvider(RestClient.builder().build(), "12345", "secret", "", BACKEND);
    }

    @Test
    @DisplayName("is an activity provider — feeds My Runs")
    void isActivityKind() {
        assertThat(configured().getType()).isEqualTo(FitnessProviderType.STRAVA);
        assertThat(configured()).isInstanceOf(ActivityFitnessProvider.class);
    }

    @Test
    @DisplayName("blank credentials mean unavailable, not a broken redirect")
    void unconfiguredIsReported() {
        RealStravaProvider blank = new RealStravaProvider(RestClient.builder().build(), "", "", "", BACKEND);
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

    // ── Data calls, against a stubbed strava.com (phase_cf) ─────────────────

    private RestClient.Builder builder;
    private org.springframework.test.web.client.MockRestServiceServer server;

    private RealStravaProvider stubbed() {
        builder = RestClient.builder();
        server = org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).build();
        return new RealStravaProvider(builder.build(), "12345", "secret", "", BACKEND);
    }

    private static final String ACTIVITY = """
            {"id": 98765, "name": "Morning Run", "sport_type": "Run", "type": "Run",
             "start_date": "2026-10-06T04:30:00Z", "distance": 5240.0, "moving_time": 1721,
             "elapsed_time": 1800, "total_elevation_gain": 42.0, "average_speed": 3.045,
             "max_speed": 4.1, "average_heartrate": 158.0, "max_heartrate": 174.0,
             "start_latlng": [31.2355, 29.9478], "end_latlng": [31.2356, 29.9479],
             "map": {"summary_polyline": "abc~d"}, "calories": 362.0, "description": "Felt strong",
             "athlete": {"id": 4242}}
            """;

    @Test
    @DisplayName("the redirect_uri can be set outright (STRAVA_REDIRECT_URI)")
    void redirectUriOverride() {
        RealStravaProvider p = new RealStravaProvider(RestClient.builder().build(), "1", "s",
                "https://api.fitlink.example/api/fitness/strava/callback", BACKEND);
        assertThat(p.buildAuthorizationUrl("s")).contains(
                "redirect_uri=https%3A%2F%2Fapi.fitlink.example%2Fapi%2Ffitness%2Fstrava%2Fcallback");
    }

    @Test
    @DisplayName("a Strava activity maps field by field, sport_type preferred, start time in local time")
    void mapsDetailedActivity() {
        RealStravaProvider p = stubbed();
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                        "https://www.strava.com/api/v3/activities/98765"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                        "Authorization", "Bearer tok"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        ACTIVITY, org.springframework.http.MediaType.APPLICATION_JSON));

        ActivityFitnessProvider.ProviderActivity a = p.fetchActivity("tok", "98765").orElseThrow();
        assertThat(a.providerActivityId()).isEqualTo("98765");
        assertThat(a.type()).isEqualTo("Run");
        assertThat(a.distanceMeters()).isEqualTo(5240.0);
        assertThat(a.movingTimeSeconds()).isEqualTo(1721);
        assertThat(a.elapsedTimeSeconds()).isEqualTo(1800);
        assertThat(a.averageHeartRate()).isEqualTo(158.0);
        assertThat(a.maxHeartRate()).isEqualTo(174.0);
        assertThat(a.calories()).isEqualTo(362.0);
        assertThat(a.startLatitude()).isEqualTo(31.2355);
        assertThat(a.endLongitude()).isEqualTo(29.9479);
        assertThat(a.routePolyline()).isEqualTo("abc~d");
        assertThat(a.description()).isEqualTo("Felt strong");
        assertThat(a.ownerAthleteId()).isEqualTo("4242");
        assertThat(a.startedAt()).isEqualTo(java.time.OffsetDateTime.parse("2026-10-06T04:30:00Z")
                .atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime());
        server.verify();
    }

    @Test
    @DisplayName("404 on one activity means gone (how a delete is confirmed)")
    void missingActivityIsEmpty() {
        RealStravaProvider p = stubbed();
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                        "https://www.strava.com/api/v3/activities/1"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.NOT_FOUND));
        assertThat(p.fetchActivity("tok", "1")).isEmpty();
    }

    @Test
    @DisplayName("401, 429 and 5xx are told apart, never returned as an empty list")
    void failuresAreTyped() {
        for (var c : java.util.List.of(
                Map.entry(org.springframework.http.HttpStatus.UNAUTHORIZED, ProviderCallException.Kind.UNAUTHORIZED),
                Map.entry(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, ProviderCallException.Kind.RATE_LIMITED),
                Map.entry(org.springframework.http.HttpStatus.BAD_GATEWAY, ProviderCallException.Kind.UNAVAILABLE))) {
            RealStravaProvider p = stubbed();
            server.expect(org.springframework.test.web.client.ExpectedCount.once(),
                            org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                                    org.hamcrest.Matchers.startsWith("https://www.strava.com/api/v3/athlete/activities")))
                    .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(c.getKey()));
            assertThatThrownBy(() -> p.fetchActivities("tok", java.time.LocalDate.now().minusDays(7)))
                    .isInstanceOf(ProviderCallException.class)
                    .satisfies(e -> assertThat(((ProviderCallException) e).kind()).isEqualTo(c.getValue()));
        }
    }

    @Test
    @DisplayName("the list is read page by page until a short page")
    void pagesThroughActivities() {
        RealStravaProvider p = stubbed();
        StringBuilder full = new StringBuilder("[");
        for (int i = 0; i < 100; i++) full.append(i == 0 ? "" : ",").append("{\"id\":").append(i).append(",\"sport_type\":\"Run\"}");
        full.append("]");
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                        org.hamcrest.Matchers.containsString("page=1&")))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        full.toString(), org.springframework.http.MediaType.APPLICATION_JSON));
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                        org.hamcrest.Matchers.containsString("page=2&")))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        "[{\"id\":500,\"sport_type\":\"Ride\"}]", org.springframework.http.MediaType.APPLICATION_JSON));
        assertThat(p.fetchActivities("tok", java.time.LocalDate.now().minusDays(30))).hasSize(101);
        server.verify();
    }

    @Test
    @DisplayName("refresh: 400 from the token endpoint is a refused grant; 5xx is an outage, never a revocation")
    void refreshFailuresAreTyped() {
        RealStravaProvider p = stubbed();
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                        "https://www.strava.com/oauth/token"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> p.refreshTokens("r"))
                .satisfies(e -> assertThat(((ProviderCallException) e).kind()).isEqualTo(ProviderCallException.Kind.UNAUTHORIZED));

        RealStravaProvider q = stubbed();
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                        "https://www.strava.com/oauth/token"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> q.refreshTokens("r"))
                .satisfies(e -> assertThat(((ProviderCallException) e).kind()).isEqualTo(ProviderCallException.Kind.UNAVAILABLE));
    }
}
