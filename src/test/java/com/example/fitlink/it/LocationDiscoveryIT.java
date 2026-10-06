package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Location-aware discovery (phase_by). A client's position is search input on
 * gym search, coach search and coach recommendations; a provider's location is
 * fixed, stored, and written only by that provider through its own
 * PUT …/location. The client moves; the providers do not.
 */
class LocationDiscoveryIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    // Two real places in Alexandria, ~12 km apart.
    /** Sidi Gaber. */
    private static final double[] A = {31.2195, 29.9420};
    /** Montaza. */
    private static final double[] B = {31.2850, 30.0150};

    private Long client;
    private String clientToken;
    private Long gymA, gymB, gymNoPin;
    private String gymAToken, gymBToken;
    private Long coachA, coachB;
    private String coachAToken, coachBToken;

    @BeforeEach
    void world() {
        client = fixtures.client();
        clientToken = fixtures.tokenForClient(client);

        gymA = fixtures.gym();
        gymAToken = fixtures.tokenForGymManager(gymA);
        gymB = fixtures.gym();
        gymBToken = fixtures.tokenForGymManager(gymB);
        gymNoPin = fixtures.gym();

        coachA = fixtures.coach();
        coachAToken = fixtures.tokenForCoach(coachA);
        coachB = fixtures.coach();
        coachBToken = fixtures.tokenForCoach(coachB);

        // Each provider drops its own pin — the one write path there is.
        assertThat(put("/api/gyms/" + gymA + "/location", gymAToken, pin(31.2201, 29.9431)).status()).isEqualTo(200);
        assertThat(put("/api/gyms/" + gymB + "/location", gymBToken, pin(31.2861, 30.0162)).status()).isEqualTo(200);
        assertThat(put("/api/coaches/" + coachA + "/location", coachAToken, pin(31.2190, 29.9410)).status()).isEqualTo(200);
        assertThat(put("/api/coaches/" + coachB + "/location", coachBToken, pin(31.2845, 30.0141)).status()).isEqualTo(200);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    /** A null token is an anonymous caller. One shared client, like the base's. */
    private static final java.net.http.HttpClient HTTP = java.net.http.HttpClient.newHttpClient();

    private HttpReply put(String path, String token, String json) {
        try {
            var b = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "application/json")
                    .PUT(java.net.http.HttpRequest.BodyPublishers.ofString(json));
            if (token != null) b.header("Authorization", "Bearer " + token);
            var r = HTTP.send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String pin(Double lat, Double lng) {
        return "{\"latitude\":" + lat + ",\"longitude\":" + lng + "}";
    }

    private static JsonNode json(HttpReply reply) {
        try {
            return JSON.readTree(reply.body());
        } catch (Exception e) {
            throw new AssertionError("not JSON: " + reply.body(), e);
        }
    }

    private static String near(double[] at) {
        return "latitude=" + at[0] + "&longitude=" + at[1];
    }

    /** The ids of the reply's rows, in order, keeping only the ones this test made. */
    private static List<Long> ids(HttpReply reply, List<Long> ours) {
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        List<Long> out = new ArrayList<>();
        for (JsonNode row : json(reply)) {
            long id = row.get("id").asLong();
            if (ours.contains(id)) out.add(id);
        }
        return out;
    }

    private static Map<Long, Double> distances(HttpReply reply) {
        Map<Long, Double> out = new java.util.HashMap<>();
        for (JsonNode row : json(reply)) {
            JsonNode km = row.get("distanceKm");
            out.put(row.get("id").asLong(), km == null || km.isNull() ? null : km.asDouble());
        }
        return out;
    }

    private Map<String, Object> stored(String table, Long id) {
        return jdbc.queryForMap("SELECT latitude, longitude FROM " + table + " WHERE id = ?", id);
    }

    // ── gyms ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("gyms: nearest first from where the client is; the order follows the client; the gyms never move")
    void gymsFollowTheClient() {
        Map<String, Object> aBefore = stored("gyms", gymA);
        Map<String, Object> bBefore = stored("gyms", gymB);
        List<Long> ours = List.of(gymA, gymB, gymNoPin);

        HttpReply atA = httpGet("/api/gyms/search?sort=distance&" + near(A), clientToken);
        assertThat(ids(atA, ours)).containsExactly(gymA, gymB, gymNoPin);
        Map<Long, Double> kmAtA = distances(atA);
        assertThat(kmAtA.get(gymA)).isLessThan(0.3);
        assertThat(kmAtA.get(gymB)).isBetween(9.0, 13.0);
        assertThat(kmAtA.get(gymNoPin)).as("no pin, no distance").isNull();

        // The client moves to Montaza.
        HttpReply atB = httpGet("/api/gyms/search?sort=distance&" + near(B), clientToken);
        assertThat(ids(atB, ours)).containsExactly(gymB, gymA, gymNoPin);
        Map<Long, Double> kmAtB = distances(atB);
        assertThat(kmAtB.get(gymB)).isLessThan(0.3);
        assertThat(kmAtB.get(gymA)).isBetween(9.0, 13.0);

        // Two searches from two places later, the gyms are exactly where they were.
        assertThat(stored("gyms", gymA)).isEqualTo(aBefore);
        assertThat(stored("gyms", gymB)).isEqualTo(bBefore);
        assertThat(aBefore).containsEntry("latitude", 31.2201).containsEntry("longitude", 29.9431);

        // The reply carries the gyms' fixed locations and never the client's.
        assertThat(atB.body()).doesNotContain(String.valueOf(B[0])).doesNotContain(String.valueOf(B[1]));
        JsonNode rowA = null;
        for (JsonNode row : json(atB)) if (row.get("id").asLong() == gymA) rowA = row;
        assertThat(rowA.get("latitude").asDouble()).isEqualTo(31.2201);
        assertThat(rowA.get("longitude").asDouble()).isEqualTo(29.9431);
    }

    @Test
    @DisplayName("gyms: a radius drops the far and the unpinned; without sort the order is untouched; other filters still apply")
    void gymRadiusAndFilters() {
        List<Long> ours = List.of(gymA, gymB, gymNoPin);
        assertThat(ids(httpGet("/api/gyms/search?sort=distance&radiusKm=5&" + near(A), clientToken), ours))
                .containsExactly(gymA);

        // No sort: the endpoint's own order, with distances reported.
        HttpReply plain = httpGet("/api/gyms/search?" + near(A), clientToken);
        HttpReply noLocation = httpGet("/api/gyms/search", clientToken);
        assertThat(ids(plain, ours)).containsExactlyElementsOf(ids(noLocation, ours));
        assertThat(distances(plain).get(gymB)).isNotNull();
        assertThat(distances(noLocation).get(gymB)).as("no position sent, no distance").isNull();

        // Location composes with the name search instead of overriding it.
        String nameOfB = json(httpGet("/api/gyms/" + gymB, clientToken)).get("businessName").asText();
        assertThat(ids(httpGet("/api/gyms/search?sort=distance&search="
                + nameOfB.replace(" ", "%20") + "&" + near(A), clientToken), ours)).containsExactly(gymB);
    }

    // ── coaches ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("coaches: search and recommendations order by distance from the client; the coaches never move")
    void coachesFollowTheClient() {
        Map<String, Object> aBefore = stored("coach_profiles", coachA);
        Map<String, Object> bBefore = stored("coach_profiles", coachB);
        List<Long> ours = List.of(coachA, coachB);

        assertThat(ids(httpGet("/api/coaches/search?sort=distance&" + near(A), clientToken), ours))
                .containsExactly(coachA, coachB);
        assertThat(ids(httpGet("/api/coaches/search?sort=distance&" + near(B), clientToken), ours))
                .containsExactly(coachB, coachA);

        String rec = "/api/coaches/recommended?clientProfileId=" + client + "&sort=distance&";
        HttpReply recAtA = httpGet(rec + near(A), clientToken);
        assertThat(ids(recAtA, ours)).containsExactly(coachA, coachB);
        assertThat(distances(recAtA).get(coachA)).isLessThan(0.3);
        HttpReply recAtB = httpGet(rec + near(B), clientToken);
        assertThat(ids(recAtB, ours)).containsExactly(coachB, coachA);
        assertThat(distances(recAtB).get(coachA)).isBetween(9.0, 13.0);

        assertThat(ids(httpGet("/api/coaches/search?sort=distance&radiusKm=3&" + near(B), clientToken), ours))
                .containsExactly(coachB);

        assertThat(stored("coach_profiles", coachA)).isEqualTo(aBefore);
        assertThat(stored("coach_profiles", coachB)).isEqualTo(bBefore);
        assertThat(recAtB.body()).doesNotContain(String.valueOf(B[0]));
    }

    @Test
    @DisplayName("a gym-employed coach without their own pin is found at their gym; their own pin wins once set")
    void employedCoachUsesGymLocation() {
        Long employed = fixtures.coach();
        fixtures.affiliate(employed, gymB);

        JsonNode profile = json(httpGet("/api/coaches/" + employed, clientToken));
        assertThat(profile.get("latitude").asDouble()).isEqualTo(31.2861);
        assertThat(profile.get("locationFromGym").asBoolean()).isTrue();
        assertThat(stored("coach_profiles", employed).get("latitude")).as("derived, not copied").isNull();

        HttpReply atB = httpGet("/api/coaches/search?sort=distance&radiusKm=3&" + near(B), clientToken);
        assertThat(ids(atB, List.of(employed))).containsExactly(employed);

        assertThat(put("/api/coaches/" + employed + "/location", fixtures.tokenForCoach(employed),
                pin(31.2190, 29.9410)).status()).isEqualTo(200);
        JsonNode after = json(httpGet("/api/coaches/" + employed, clientToken));
        assertThat(after.get("latitude").asDouble()).isEqualTo(31.2190);
        assertThat(after.path("locationFromGym").asBoolean(false)).isFalse();
    }

    // ── validation ────────────────────────────────────────────────────────

    @Test
    @DisplayName("malformed positions, radii and sorts are 400s, on every discovery endpoint")
    void malformedRequestsRejected() {
        String rec = "/api/coaches/recommended?clientProfileId=" + client + "&";
        for (String base : List.of("/api/gyms/search?", "/api/coaches/search?", rec)) {
            for (String bad : List.of(
                    "latitude=91&longitude=29.9",
                    "latitude=-90.5&longitude=29.9",
                    "latitude=31.2&longitude=181",
                    "latitude=31.2&longitude=-180.01",
                    "latitude=31.2",
                    "longitude=29.9",
                    "latitude=abc&longitude=29.9",
                    "latitude=NaN&longitude=29.9",
                    "latitude=31.2&longitude=29.9&radiusKm=0",
                    "latitude=31.2&longitude=29.9&radiusKm=-3",
                    "latitude=31.2&longitude=29.9&radiusKm=5000",
                    "latitude=31.2&longitude=29.9&sort=price",
                    "radiusKm=5",
                    "sort=distance")) {
                HttpReply reply = httpGet(base + bad, clientToken);
                assertThat(reply.status()).as(base + bad + " → " + reply.body()).isEqualTo(400);
            }
        }
        assertThat(put("/api/gyms/" + gymA + "/location", gymAToken, pin(95.0, 29.9)).status()).isEqualTo(400);
        assertThat(put("/api/gyms/" + gymA + "/location", gymAToken, pin(31.2, null)).status()).isEqualTo(400);
        assertThat(put("/api/coaches/" + coachA + "/location", coachAToken, pin(31.2, -200.0)).status()).isEqualTo(400);
        assertThat(stored("gyms", gymA)).containsEntry("latitude", 31.2201);
    }

    @Test
    @DisplayName("a provider clears its pin with nulls; it then has no distance and sorts last")
    void clearingAPin() {
        assertThat(put("/api/gyms/" + gymA + "/location", gymAToken, pin(null, null)).status()).isEqualTo(200);
        assertThat(stored("gyms", gymA).get("latitude")).isNull();
        HttpReply atA = httpGet("/api/gyms/search?sort=distance&" + near(A), clientToken);
        assertThat(ids(atA, List.of(gymA, gymB))).containsExactly(gymB, gymA);
        assertThat(distances(atA).get(gymA)).isNull();
    }

    // ── sign-up ───────────────────────────────────────────────────────────

    private static final java.util.concurrent.atomic.AtomicInteger SIGNUPS = new java.util.concurrent.atomic.AtomicInteger();

    private static String pdf() {
        return "data:application/pdf;base64," + java.util.Base64.getEncoder()
                .encodeToString("%PDF-1.4\nreal enough\n%%EOF".getBytes());
    }

    private String coachSignup(String email, String location) {
        int n = SIGNUPS.incrementAndGet();
        Long specialty = jdbc.queryForObject(
                "INSERT INTO specialties (name) VALUES (?) RETURNING id", Long.class, "Strength " + n);
        return "{\"email\":\"" + email + "\",\"password\":\"Str0ng!Pass\",\"fullName\":\"Pin Coach\","
                + "\"phoneNumber\":\"0101" + String.format("%07d", n) + "\",\"dateOfBirth\":\"1995-01-01\","
                + "\"gender\":\"male\",\"trainingHistory\":[{\"gymName\":\"Somewhere\",\"startYear\":2018,\"endYear\":2022}],"
                + "\"certificationPdf\":\"" + pdf() + "\",\"specialtyIds\":[" + specialty + "],"
                + "\"isIndependent\":true,\"offersOnline\":false,\"city\":\"Alexandria\","
                + "\"nationalId\":\"2950101" + String.format("%07d", n) + "\"" + location + "}";
    }

    private String gymSignup(String email, String location) {
        int n = SIGNUPS.incrementAndGet();
        return "{\"email\":\"" + email + "\",\"password\":\"Str0ng!Pass\",\"fullName\":\"Pin Manager\","
                + "\"phoneNumber\":\"0102" + String.format("%07d", n) + "\",\"dateOfBirth\":\"1990-01-01\","
                + "\"gender\":\"female\",\"businessName\":\"Pin Gym " + n + "\",\"registrationNumber\":\"PIN-" + n + "\","
                + "\"buildingNumber\":\"1\",\"streetName\":\"Corniche\",\"area\":\"Sidi Gaber\",\"city\":\"Alexandria\","
                + "\"governorate\":\"Alexandria\"" + location + "}";
    }

    private int accounts(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email);
    }

    @Test
    @DisplayName("sign-up: a coach and a gym can drop their pin while registering; it is their fixed location")
    void signUpWithAPin() {
        HttpReply coach = post("/api/auth/register/coach", null, null,
                coachSignup("pin-coach@it.test", ",\"latitude\":31.2190,\"longitude\":29.9410"));
        assertThat(coach.status()).as(coach.body()).isEqualTo(201);
        assertThat(jdbc.queryForMap("SELECT c.latitude, c.longitude FROM coach_profiles c JOIN users u ON u.id = c.user_id "
                + "WHERE u.email = 'pin-coach@it.test'")).containsEntry("latitude", 31.2190).containsEntry("longitude", 29.9410);

        HttpReply gym = post("/api/gyms/register", null, null,
                gymSignup("pin-gym@it.test", ",\"latitude\":31.2861,\"longitude\":30.0162"));
        assertThat(gym.status()).as(gym.body()).isIn(200, 201);
        assertThat(json(gym).get("latitude").asDouble()).isEqualTo(31.2861);

        // No pin is still a valid sign-up — it can be set from the profile later.
        HttpReply noPin = post("/api/auth/register/coach", null, null, coachSignup("no-pin@it.test", ""));
        assertThat(noPin.status()).as(noPin.body()).isEqualTo(201);
        assertThat(jdbc.queryForMap("SELECT c.latitude FROM coach_profiles c JOIN users u ON u.id = c.user_id "
                + "WHERE u.email = 'no-pin@it.test'").get("latitude")).isNull();
    }

    @Test
    @DisplayName("coach sign-up is capped at five successful accounts an hour per address; failures do not count")
    void coachSignUpRateLimited() {
        // A failed attempt stores nothing, so it does not use up the allowance.
        HttpReply bad = post("/api/auth/register/coach", null, null,
                coachSignup("limit-bad@it.test", ",\"latitude\":95,\"longitude\":29.9"));
        assertThat(bad.status()).isEqualTo(400);
        for (int i = 1; i <= 5; i++) {
            HttpReply ok = post("/api/auth/register/coach", null, null, coachSignup("limit-" + i + "@it.test", ""));
            assertThat(ok.status()).as(ok.body()).isEqualTo(201);
        }
        HttpReply sixth = post("/api/auth/register/coach", null, null, coachSignup("limit-6@it.test", ""));
        assertThat(sixth.status()).as(sixth.body()).isEqualTo(429);
        // Refused before anything was created or uploaded.
        assertThat(accounts("limit-6@it.test")).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM files", Long.class)).isEqualTo(5);
        // Client sign-up is not affected.
        assertThat(post("/api/auth/register/client", null, null, "{}").status()).isNotEqualTo(429);
    }

    @Test
    @DisplayName("sign-up: a malformed pin is refused before any account exists")
    void signUpWithABadPin() {
        for (String bad : List.of(",\"latitude\":95,\"longitude\":29.9", ",\"latitude\":31.2",
                ",\"latitude\":31.2,\"longitude\":-181")) {
            HttpReply coach = post("/api/auth/register/coach", null, null, coachSignup("bad-coach@it.test", bad));
            assertThat(coach.status()).as(bad + " → " + coach.body()).isEqualTo(400);
            HttpReply gym = post("/api/gyms/register", null, null, gymSignup("bad-gym@it.test", bad));
            assertThat(gym.status()).as(bad + " → " + gym.body()).isEqualTo(400);
        }
        assertThat(accounts("bad-coach@it.test")).isZero();
        assertThat(accounts("bad-gym@it.test")).isZero();
    }

    // ── security ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("only the provider itself can move its pin — not a client, another gym, another coach, or nobody")
    void onlyTheOwnerMovesAPin() {
        Map<String, Object> gymBefore = stored("gyms", gymA);
        Map<String, Object> coachBefore = stored("coach_profiles", coachA);
        String moved = pin(B[0], B[1]);
        // Wrong role: 403 (RolePolicy). Right role, someone else's record: 404,
        // OwnershipGuard's rule — it never confirms the id exists.

        assertThat(put("/api/gyms/" + gymA + "/location", clientToken, moved).status()).isEqualTo(403);
        assertThat(put("/api/gyms/" + gymA + "/location", gymBToken, moved).status()).isEqualTo(404);
        assertThat(put("/api/gyms/" + gymA + "/location", coachAToken, moved).status()).isEqualTo(403);
        assertThat(put("/api/gyms/" + gymA + "/location", null, moved).status()).isEqualTo(401);

        assertThat(put("/api/coaches/" + coachA + "/location", clientToken, moved).status()).isEqualTo(403);
        assertThat(put("/api/coaches/" + coachA + "/location", coachBToken, moved).status()).isEqualTo(404);
        assertThat(put("/api/coaches/" + coachA + "/location", gymAToken, moved).status()).isEqualTo(403);
        assertThat(put("/api/coaches/" + coachA + "/location", null, moved).status()).isEqualTo(401);

        // The gym's general profile edit takes no coordinates: sending some there
        // changes nothing either.
        HttpReply edit = patch("/api/gyms/" + gymA, gymAToken,
                "{\"bio\":\"Still here\",\"latitude\":" + B[0] + ",\"longitude\":" + B[1] + "}");
        assertThat(edit.status()).as(edit.body()).isIn(200, 400);

        assertThat(stored("gyms", gymA)).isEqualTo(gymBefore);
        assertThat(stored("coach_profiles", coachA)).isEqualTo(coachBefore);
    }
}
