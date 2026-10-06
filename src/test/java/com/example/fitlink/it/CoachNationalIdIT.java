package com.example.fitlink.it;

import com.example.fitlink.common.crypto.TokenCipher;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The coach's Egyptian national ID (phase_cd, owner brief 2026-10-05): required
 * at sign-up, 14 digits, stored only encrypted, and read back in exactly one
 * place — the admin's single-coach reveal.
 */
class CoachNationalIdIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger N = new AtomicInteger();
    private static final String ID = "29501011234567";

    @Autowired private TokenCipher cipher;

    private String signup(String email, String nationalIdJson) {
        int n = N.incrementAndGet();
        Long specialty = jdbc.queryForObject(
                "INSERT INTO specialties (name) VALUES (?) RETURNING id", Long.class, "NID " + n);
        String pdf = "data:application/pdf;base64,"
                + Base64.getEncoder().encodeToString("%PDF-1.4\nreal enough\n%%EOF".getBytes());
        return "{\"email\":\"" + email + "\",\"password\":\"Str0ng!Pass\",\"fullName\":\"Nid Coach\","
                + "\"phoneNumber\":\"0103" + String.format("%07d", n) + "\",\"dateOfBirth\":\"1995-01-01\","
                + "\"gender\":\"male\",\"trainingHistory\":[{\"gymName\":\"Somewhere\",\"startYear\":2018,\"endYear\":2022}],"
                + "\"certificationPdf\":\"" + pdf + "\",\"specialtyIds\":[" + specialty + "],"
                + "\"isIndependent\":true,\"offersOnline\":false" + nationalIdJson + "}";
    }

    private HttpReply register(String email, String nationalIdJson) {
        return post("/api/auth/register/coach", null, null, signup(email, nationalIdJson));
    }

    private Long coachIdOf(String email) {
        return jdbc.queryForObject("SELECT c.id FROM coach_profiles c JOIN users u ON u.id = c.user_id WHERE u.email = ?",
                Long.class, email);
    }

    private static JsonNode json(String body) {
        try { return JSON.readTree(body); } catch (Exception e) { throw new AssertionError(body, e); }
    }

    @Test
    @DisplayName("sign-up requires a 14-digit national ID; refusals create nothing")
    void requiredAndValidated() {
        for (String bad : new String[] {"", ",\"nationalId\":\"\"", ",\"nationalId\":\"2950101123456\"",
                ",\"nationalId\":\"295010112345678\"", ",\"nationalId\":\"2950101123456A\"",
                ",\"nationalId\":\"+2950101123456\""}) {
            HttpReply r = register("bad-nid@it.test", bad);
            assertThat(r.status()).as(bad + " → " + r.body()).isEqualTo(400);
            assertThat(r.body()).doesNotContain("2950101123456");   // the number is never echoed
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = 'bad-nid@it.test'", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Arabic-Indic digits, spaces and dashes are folded; only ciphertext is stored")
    void storedEncryptedAndNormalised() {
        HttpReply r = register("arabic-nid@it.test", ",\"nationalId\":\"٢٩٥ ٠١٠١-١٢٣٤٥٦٧\"");
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        assertThat(r.body()).doesNotContain(ID);

        String stored = jdbc.queryForObject(
                "SELECT national_id_encrypted FROM coach_profiles WHERE id = ?", String.class, coachIdOf("arabic-nid@it.test"));
        assertThat(stored).isNotBlank().doesNotContain(ID).doesNotContain("2950101");
        assertThat(cipher.decrypt(stored)).isEqualTo(ID);
    }

    @Test
    @DisplayName("no coach response carries it — the admin's pending list and public profile included")
    void neverInCoachResponses() {
        assertThat(register("hidden-nid@it.test", ",\"nationalId\":\"" + ID + "\"").status()).isEqualTo(201);
        Long coach = coachIdOf("hidden-nid@it.test");
        String admin = fixtures.adminToken();

        HttpReply pending = httpGet("/api/admin/coaches/pending", admin);
        assertThat(pending.status()).isEqualTo(200);
        assertThat(pending.body()).contains("Nid Coach").doesNotContain(ID).doesNotContainIgnoringCase("nationalId");

        HttpReply own = httpGet("/api/coaches/" + coach, fixtures.tokenForCoach(coach));
        assertThat(own.status()).as(own.body()).isEqualTo(200);
        assertThat(own.body()).doesNotContain(ID).doesNotContainIgnoringCase("nationalId");
    }

    @Test
    @DisplayName("only admin may reveal it, one coach at a time, never cached")
    void adminReveal() throws Exception {
        assertThat(register("reveal-nid@it.test", ",\"nationalId\":\"" + ID + "\"").status()).isEqualTo(201);
        Long coach = coachIdOf("reveal-nid@it.test");
        String path = "/api/admin/coaches/" + coach + "/national-id";

        HttpResponse<String> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + fixtures.adminToken()).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        assertThat(json(r.body()).get("nationalId").asText()).isEqualTo(ID);
        assertThat(r.headers().firstValue("Cache-Control").orElse("")).contains("no-store");

        // The coach themself, another coach, a client and a gym: refused by role.
        Long gym = fixtures.gym();
        for (String token : new String[] {fixtures.tokenForCoach(coach), fixtures.tokenForCoach(fixtures.coach()),
                fixtures.tokenForClient(fixtures.client()), fixtures.tokenForGymManager(gym)}) {
            HttpReply refused = httpGet(path, token);
            assertThat(refused.status()).isEqualTo(403);
            assertThat(refused.body()).doesNotContain(ID);
        }
        assertThat(httpGet(path, null).status()).isIn(401, 403);

        // A coach from before the field existed has none; an unknown coach is 404.
        Long older = fixtures.coach();
        HttpReply none = httpGet("/api/admin/coaches/" + older + "/national-id", fixtures.adminToken());
        assertThat(none.status()).isEqualTo(200);
        assertThat(json(none.body()).path("nationalId").isMissingNode() || json(none.body()).get("nationalId").isNull()).isTrue();
        assertThat(httpGet("/api/admin/coaches/999999999/national-id", fixtures.adminToken()).status()).isEqualTo(404);
    }
}
