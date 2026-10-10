package com.example.fitlink.it;

import com.example.fitlink.fitness.provider.MockStravaProvider;
import com.example.fitlink.fitness.service.StravaWebhookService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Strava-compliant retention switch (both keep-* flags false): a run
 * deleted on Strava is deleted here, and disconnecting deletes the Strava
 * runs. The owner's default (both true) is covered by {@link MyRunsIT}.
 */
@TestPropertySource(properties = {
        "fitlink.fitness.runs.keep-after-disconnect=false",
        "fitlink.fitness.runs.keep-source-deleted=false"})
class MyRunsRetentionIT extends IntegrationTestBase {

    @Autowired private MockStravaProvider mock;
    @Autowired private StravaWebhookService webhooks;
    @Autowired private com.example.fitlink.common.util.RateLimiter rateLimiter;

    @BeforeEach
    void freshStrava() {
        mock.reset();
        rateLimiter.clearPrefix("fitness:");
    }

    private Long userId(Long profile) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, profile);
    }

    /** Start, then complete as the signed-in app does after the callback. */
    private void connect(String token) throws Exception {
        HttpReply start = post("/api/fitness/strava/connect", token, null, "{}");
        URI url = URI.create(new ObjectMapper().readTree(start.body()).get("authorizationUrl").asText());
        String code = null, state = null;
        for (String kv : url.getRawQuery().split("&")) {
            String[] p = kv.split("=", 2);
            String v = java.net.URLDecoder.decode(p[1], java.nio.charset.StandardCharsets.UTF_8);
            if (p[0].equals("code")) code = v;
            if (p[0].equals("state")) state = v;
        }
        HttpReply done = post("/api/fitness/strava/complete", token, null,
                new ObjectMapper().writeValueAsString(java.util.Map.of("code", code, "state", state)));
        assertThat(done.body()).contains("connected");
    }

    private int runs(Long user) {
        return jdbc.queryForObject("SELECT count(*) FROM runs WHERE user_id = ?", Integer.class, user);
    }

    @Test
    @DisplayName("delete on Strava → the row is deleted, not hidden")
    void deleteFollowsStrava() throws Exception {
        Long profile = fixtures.client();
        Long user = userId(profile);
        connect(fixtures.tokenForClient(profile));
        String athlete = String.valueOf(MockStravaProvider.ATHLETE_BASE + user);
        String id = jdbc.queryForObject("SELECT source_activity_id FROM runs WHERE user_id = ? AND name = 'Morning Run'",
                String.class, user);
        mock.deleteRun(athlete, id);
        post("/api/fitness/strava/webhook", null, null, "{\"object_type\":\"activity\",\"aspect_type\":\"delete\","
                + "\"object_id\":" + id + ",\"owner_id\":" + athlete + ",\"event_time\":1759800001}");
        webhooks.processPending();
        assertThat(runs(user)).isEqualTo(5);
    }

    @Test
    @DisplayName("disconnect → that client's Strava runs are deleted")
    void disconnectDeletes() throws Exception {
        Long profile = fixtures.client();
        Long user = userId(profile);
        String token = fixtures.tokenForClient(profile);
        connect(token);
        assertThat(runs(user)).isEqualTo(6);
        assertThat(delete("/api/fitness/strava", token).status()).isEqualTo(204);
        assertThat(runs(user)).isZero();
    }
}
