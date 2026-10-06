package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Where a coach is found, decided by their gym answer at sign-up (owner brief
 * 2026-10-05):
 * <ul>
 *   <li>no gym — independent, their own pin, optional;</li>
 *   <li>a FitLink gym — a real gym relationship, placed at the gym's pin by
 *       derivation (no pin of their own is accepted);</li>
 *   <li>a gym not on FitLink — independent, no gym relationship, no gym
 *       created; they must pin where they train.</li>
 * </ul>
 */
class CoachSignupLocationIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger N = new AtomicInteger();
    /** The gym's pin (Sidi Gaber) and somewhere else (Montaza). */
    private static final double[] GYM = {31.2195, 29.9420};
    private static final double[] ELSEWHERE = {31.2850, 30.0150};

    private String signup(String email, String affiliationJson) {
        int n = N.incrementAndGet();
        Long specialty = jdbc.queryForObject(
                "INSERT INTO specialties (name) VALUES (?) RETURNING id", Long.class, "Loc " + n);
        String pdf = "data:application/pdf;base64,"
                + Base64.getEncoder().encodeToString("%PDF-1.4\nreal enough\n%%EOF".getBytes());
        return "{\"email\":\"" + email + "\",\"password\":\"Str0ng!Pass\",\"fullName\":\"Loc Coach\","
                + "\"phoneNumber\":\"0104" + String.format("%07d", n) + "\",\"dateOfBirth\":\"1995-01-01\","
                + "\"gender\":\"male\",\"trainingHistory\":[{\"gymName\":\"Somewhere\",\"startYear\":2018,\"endYear\":2022}],"
                + "\"certificationPdf\":\"" + pdf + "\",\"specialtyIds\":[" + specialty + "],"
                + "\"offersOnline\":false,\"nationalId\":\"2950101" + String.format("%07d", n) + "\","
                + affiliationJson + "}";
    }

    private HttpReply register(String email, String affiliationJson) {
        return post("/api/auth/register/coach", null, null, signup(email, affiliationJson));
    }

    private static String pin(double[] at) {
        return ",\"latitude\":" + at[0] + ",\"longitude\":" + at[1];
    }

    private Long pinnedGym() {
        Long gym = fixtures.gym();
        jdbc.update("UPDATE gyms SET latitude = ?, longitude = ? WHERE id = ?", GYM[0], GYM[1], gym);
        return gym;
    }

    private Map<String, Object> row(String email) {
        return jdbc.queryForMap("SELECT c.is_independent, c.affiliated_gym_id, c.affiliated_gym_name, "
                + "c.latitude, c.longitude FROM coach_profiles c JOIN users u ON u.id = c.user_id "
                + "WHERE u.email = ?", email);
    }

    private int accounts(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email);
    }

    private int gyms() {
        return jdbc.queryForObject("SELECT count(*) FROM gyms", Integer.class);
    }

    private JsonNode coachProfile(String email) {
        Long id = jdbc.queryForObject("SELECT c.id FROM coach_profiles c JOIN users u ON u.id = c.user_id "
                + "WHERE u.email = ?", Long.class, email);
        HttpReply r = httpGet("/api/coaches/" + id, fixtures.adminToken());
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        try { return JSON.readTree(r.body()); } catch (Exception e) { throw new AssertionError(r.body(), e); }
    }

    @Test
    @DisplayName("no gym: independent, their own pin, no gym relationship")
    void independent() {
        HttpReply r = register("solo@it.test", "\"isIndependent\":true" + pin(ELSEWHERE));
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        assertThat(row("solo@it.test"))
                .containsEntry("is_independent", true)
                .containsEntry("affiliated_gym_id", null)
                .containsEntry("latitude", ELSEWHERE[0]).containsEntry("longitude", ELSEWHERE[1]);
    }

    @Test
    @DisplayName("a FitLink gym: the relationship is stored and the coach is found at the gym's pin, not a copy")
    void fitLinkGym() {
        Long gym = pinnedGym();

        // The directory a signed-out sign-up reads carries the gym's pin.
        HttpReply dir = httpGet("/api/gyms/directory", null);
        assertThat(dir.status()).isEqualTo(200);
        assertThat(dir.body()).contains("\"latitude\":" + GYM[0]).contains("\"longitude\":" + GYM[1]);

        HttpReply r = register("at-gym@it.test", "\"isIndependent\":false,\"affiliatedGymId\":" + gym);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        assertThat(row("at-gym@it.test"))
                .containsEntry("is_independent", false)
                .containsEntry("affiliated_gym_id", gym)
                .containsEntry("affiliated_gym_name", null)
                .as("derived, not copied").containsEntry("latitude", null);

        JsonNode profile = coachProfile("at-gym@it.test");
        assertThat(profile.get("latitude").asDouble()).isEqualTo(GYM[0]);
        assertThat(profile.get("locationFromGym").asBoolean()).isTrue();

        // The gym moves: its coach moves with it.
        jdbc.update("UPDATE gyms SET latitude = ?, longitude = ? WHERE id = ?", ELSEWHERE[0], ELSEWHERE[1], gym);
        assertThat(coachProfile("at-gym@it.test").get("latitude").asDouble()).isEqualTo(ELSEWHERE[0]);
    }

    @Test
    @DisplayName("a FitLink gym plus a pin of their own is refused; nothing is created")
    void fitLinkGymRefusesOwnPin() {
        Long gym = pinnedGym();
        HttpReply r = register("gym-and-pin@it.test",
                "\"isIndependent\":false,\"affiliatedGymId\":" + gym + pin(ELSEWHERE));
        assertThat(r.status()).as(r.body()).isEqualTo(400);
        assertThat(accounts("gym-and-pin@it.test")).isZero();
    }

    @Test
    @DisplayName("a gym that is not listed (pending) cannot be picked; nothing is created")
    void unlistedGymRefused() {
        Long pending = fixtures.pendingGym();
        HttpReply r = register("pending-gym@it.test", "\"isIndependent\":false,\"affiliatedGymId\":" + pending);
        assertThat(r.status()).as(r.body()).isEqualTo(404);
        assertThat(accounts("pending-gym@it.test")).isZero();
    }

    @Test
    @DisplayName("a gym not on FitLink: must pin; stored as independent with their own pin, no gym created or linked")
    void externalGym() {
        int gymsBefore = gyms();

        HttpReply noPin = register("ext-nopin@it.test",
                "\"isIndependent\":false,\"affiliatedGymName\":\"Corner Gym\"");
        assertThat(noPin.status()).as(noPin.body()).isEqualTo(400);
        assertThat(accounts("ext-nopin@it.test")).isZero();

        HttpReply r = register("ext@it.test",
                "\"isIndependent\":false,\"affiliatedGymName\":\"Corner Gym\"" + pin(ELSEWHERE));
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        assertThat(row("ext@it.test"))
                .containsEntry("is_independent", true)
                .containsEntry("affiliated_gym_id", null)
                .containsEntry("affiliated_gym_name", "Corner Gym")
                .containsEntry("latitude", ELSEWHERE[0]).containsEntry("longitude", ELSEWHERE[1]);
        assertThat(gyms()).as("no gym is created from a coach's sign-up").isEqualTo(gymsBefore);

        JsonNode profile = coachProfile("ext@it.test");
        assertThat(profile.get("locationFromGym").asBoolean()).isFalse();
        assertThat(profile.path("affiliatedGymId").isNumber()).as("null fields are left out").isFalse();
    }
}
