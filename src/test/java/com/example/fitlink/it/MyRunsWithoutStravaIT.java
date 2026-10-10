package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * STRAVA_ENABLED=false and no mock — production before real access exists.
 * The application starts, Strava reports unavailable, and runs already in
 * FitLink are listed, detailed and totalled with no provider at all.
 */
@TestPropertySource(properties = {
        "fitlink.fitness.strava.enabled=false",
        "fitlink.fitness.strava.mock-enabled=false"})
class MyRunsWithoutStravaIT extends IntegrationTestBase {

    @Test
    @DisplayName("no Strava: unavailable to connect, stored runs fully readable")
    void storedRunsWithoutProvider() {
        Long profile = fixtures.client();
        Long user = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, profile);
        String token = fixtures.tokenForClient(profile);
        Long run = jdbc.queryForObject("""
                INSERT INTO runs (user_id, source, source_activity_id, name, sport_type, start_time,
                    distance_meters, moving_time_seconds, average_heartrate)
                VALUES (?, 'STRAVA', '555', 'Kept Run', 'Run', now() - interval '1 day', 5000, 1500, 150)
                RETURNING id""", Long.class, user);

        HttpReply conn = httpGet("/api/fitness/connections", token);
        assertThat(conn.body()).contains("\"available\":false").contains("\"mock\":false");
        assertThat(post("/api/fitness/strava/connect", token, null, "{}").status()).isEqualTo(409);
        assertThat(post("/api/fitness/strava/sync", token, null, "{}").status()).isEqualTo(409);
        assertThat(httpGet("/api/fitness/strava/mock/activities", token).status())
                .as("simulation endpoints do not exist").isIn(403, 404);

        assertThat(httpGet("/api/fitness/runs", token).body()).contains("Kept Run");
        HttpReply detail = httpGet("/api/fitness/runs/" + run, token);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.body()).contains("\"paceSecondsPerKm\":300.0");
        assertThat(httpGet("/api/fitness/runs/stats", token).body()).contains("\"runs\":1");
    }
}
