package com.example.fitlink.it.security;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner decision, 2026-09-18 (readiness report, round-1 question 1): a new
 * client starts closed to coach inquiries. Being open is what lets an approved
 * coach who has never worked with them read their profile, health notes and
 * progress (OwnershipGuard.mayBrowseProspect), so that has to be something the
 * client chooses, not something they get by signing up.
 *
 * <p>Existing clients keep whatever they had: phase_au changes the column's
 * default and touches no rows.
 */
class ClientsClosedByDefaultIT extends IntegrationTestBase {

    private Long signUpClient() {
        long n = System.nanoTime() % 100_000_000L;
        String phone = "010" + String.format("%08d", n);
        var reply = post("/api/auth/register/client", null, null, """
                {"password":"Str0ng!Pass","email":"closed-%d@it.fitlink","fullName":"New Client",
                 "phoneNumber":"%s","dateOfBirth":"%s","gender":"female"}
                """.formatted(n, phone, LocalDate.now().minusYears(25)));
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT cp.id FROM client_profiles cp JOIN users u ON u.id = cp.user_id "
                + "WHERE u.phone_number = ?", Long.class, phone);
    }

    private boolean blocked(Long clientProfileId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT block_coach_inquiries FROM client_profiles WHERE id = ?", Boolean.class, clientProfileId));
    }

    private HttpReply get(String path, String token) {
        try {
            var r = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path))
                    .header("Authorization", "Bearer " + token).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("A client who signs up is closed to coach inquiries, so a prospecting coach reads nothing")
    void newClientIsClosed() {
        Long client = signUpClient();
        assertThat(blocked(client)).isTrue();

        String token = fixtures.tokenForClient(client);
        assertThat(post("/api/clients/" + client + "/health/notes", token, null,
                "{\"noteType\":\"MEDICAL\",\"description\":\"asthma\"}").status()).isEqualTo(201);

        String coach = fixtures.tokenForCoach(fixtures.coach());
        assertThat(get("/api/clients/" + client + "/health/notes", coach).status()).isEqualTo(404);
        assertThat(get("/api/clients/" + client, coach).status()).isEqualTo(404);
        assertThat(get("/api/clients/search", coach).body()).doesNotContain("\"id\":" + client + ",");
    }

    @Test
    @DisplayName("Opening up is the client's choice, and it then works as before")
    void clientCanOpenUp() {
        Long client = signUpClient();
        Long userId = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
        var open = patch("/api/users/" + userId + "/client-profile", fixtures.tokenForClient(client),
                "{\"gender\":\"female\",\"blockCoachInquiries\":false}");
        assertThat(open.status()).as(open.body()).isIn(200, 204);
        assertThat(blocked(client)).isFalse();

        assertThat(get("/api/clients/" + client + "/health/notes",
                fixtures.tokenForCoach(fixtures.coach())).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("A profile save that leaves the setting out leaves it as it was, instead of failing")
    void omittedSettingIsUnchanged() {
        Long client = signUpClient();
        Long userId = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
        var save = patch("/api/users/" + userId + "/client-profile", fixtures.tokenForClient(client),
                "{\"gender\":\"female\",\"city\":\"Alexandria\"}");
        assertThat(save.status()).as(save.body()).isIn(200, 204);
        assertThat(blocked(client)).isTrue();
    }

    @Test
    @DisplayName("The column itself defaults to closed (phase_au), for any row written outside the entity")
    void columnDefaultIsClosed() {
        Long userId = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class,
                fixtures.client());
        jdbc.update("DELETE FROM client_profiles WHERE user_id = ?", userId);
        Long id = jdbc.queryForObject(
                "INSERT INTO client_profiles (user_id) VALUES (?) RETURNING id", Long.class, userId);
        assertThat(blocked(id)).isTrue();
    }
}
