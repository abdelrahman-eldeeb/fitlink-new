package com.example.fitlink.it.security;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RE-VERIFICATION PROBES (Agent 2, 2026-09-18) of the prospect-read rule
 * (OwnershipGuard.PROSPECT_READS / mayBrowseProspect). Intended: an APPROVED
 * coach may GET /api/clients/{id}, /health/notes, /health/metrics and metric
 * annotations of a client open to inquiries; nothing else, nobody else.
 */
class ReverifyProspectProbeIT extends IntegrationTestBase {

    private HttpReply send(String method, String path, String token, String json) {
        try {
            var b = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "application/json")
                    .method(method, json == null ? java.net.http.HttpRequest.BodyPublishers.noBody()
                            : java.net.http.HttpRequest.BodyPublishers.ofString(json));
            if (token != null) b.header("Authorization", "Bearer " + token);
            var r = java.net.http.HttpClient.newHttpClient().send(b.build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String field(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\"?([^\",}]+)").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    @Test
    @DisplayName("PROBE P1: only the three prospect reads open up, only for an approved coach, only GET")
    void prospectRuleIsNarrow() {
        Long client = fixtures.client(); // block_coach_inquiries defaults to false = open
        Long userId = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
        jdbc.update("UPDATE users SET phone_number='01011112222', date_of_birth='1991-02-03' WHERE id = ?", userId);
        String clientToken = fixtures.tokenForClient(client);
        send("POST", "/api/clients/" + client + "/health/notes", clientToken,
                "{\"noteType\":\"INJURY\",\"description\":\"secret knee\"}");
        var metric = send("POST", "/api/clients/" + client + "/health/metrics", clientToken,
                "{\"weightKg\":80,\"heightCm\":180}");
        String metricId = field(metric.body(), "id");

        Long approved = fixtures.coach();
        Long pending = fixtures.coach();
        jdbc.update("UPDATE coach_profiles SET approval_status='PENDING' WHERE id = ?", pending);
        Long rejected = fixtures.coach();
        jdbc.update("UPDATE coach_profiles SET approval_status='REJECTED' WHERE id = ?", rejected);
        Long gym = fixtures.gym();
        String a = fixtures.tokenForCoach(approved);

        Map<String, Integer> r = new LinkedHashMap<>();
        String base = "/api/clients/" + client;
        r.put("approved GET detail", send("GET", base, a, null).status());
        var detail = send("GET", base, a, null);
        r.put("approved GET notes", send("GET", base + "/health/notes", a, null).status());
        r.put("approved GET metrics", send("GET", base + "/health/metrics", a, null).status());
        r.put("approved GET notes/ (trailing)", send("GET", base + "/health/notes/", a, null).status());
        r.put("approved GET annotations", send("GET", "/api/health-metrics/" + metricId + "/annotations", a, null).status());
        // must stay closed
        r.put("approved POST annotation", send("POST", "/api/health-metrics/" + metricId + "/annotations", a,
                "{\"coachProfileId\":" + approved + ",\"text\":\"unsolicited\"}").status());
        r.put("approved POST note", send("POST", base + "/health/notes", a,
                "{\"noteType\":\"INJURY\",\"description\":\"x\"}").status());
        String[] closed = {"/packages", "/memberships", "/class-registrations", "/my-ratings", "/inquiries",
                "/referral-summary", "/loyalty-redemptions", "/penalty/charges", "/penalty/balance",
                "/diet/plans", "/grocery/lists", "/workout-plan-requests", "/review-eligibility",
                "/health", "/health/notes/1", "/health/metrics/extra"};
        for (String p : closed) r.put("approved GET " + p, send("GET", base + p, a, null).status());
        r.put("approved GET /api/bookings/client/{id}", send("GET", "/api/bookings/client/" + client, a, null).status());
        r.put("approved GET encoded %2F", send("GET", base + "%2Fhealth%2Fnotes", a, null).status());
        r.put("approved GET matrix ;x", send("GET", base + "/health/notes;x=1", a, null).status());
        r.put("approved GET /packages;/health/notes", send("GET", base + "/packages;/health/notes", a, null).status());
        r.put("pending GET notes", send("GET", base + "/health/notes", fixtures.tokenForCoach(pending), null).status());
        r.put("rejected GET notes", send("GET", base + "/health/notes", fixtures.tokenForCoach(rejected), null).status());
        r.put("gym GET notes", send("GET", base + "/health/notes", fixtures.tokenForGymManager(gym), null).status());
        r.put("gym GET detail", send("GET", base, fixtures.tokenForGymManager(gym), null).status());
        r.put("pending GET directory", send("GET", "/api/clients/search", fixtures.tokenForCoach(pending), null).status());
        var gymDir = send("GET", "/api/clients/search", fixtures.tokenForGymManager(fixtures.pendingGym()), null);
        r.put("PENDING gym GET directory", gymDir.status());

        jdbc.update("UPDATE client_profiles SET block_coach_inquiries = true WHERE id = ?", client);
        r.put("approved GET notes after client opts out", send("GET", base + "/health/notes", a, null).status());

        System.out.println("PROBE P1 " + r);
        System.out.println("PROBE P1 detail body as prospect: " + detail.body());
        System.out.println("PROBE P1 pending-gym directory body: " + gymDir.body());

        assertThat(detail.body()).doesNotContain("01011112222").doesNotContain("1991-02-03");
        assertThat(r.get("approved POST annotation")).isIn(403, 404);
        assertThat(r.get("approved POST note")).isIn(403, 404);
        for (String p : closed) assertThat(r.get("approved GET " + p)).as(p).isIn(403, 404);
        assertThat(r.get("approved GET /api/bookings/client/{id}")).isIn(403, 404);
        assertThat(r.get("pending GET notes")).isEqualTo(404);
        assertThat(r.get("rejected GET notes")).isEqualTo(404);
        assertThat(r.get("gym GET notes")).isEqualTo(404);
        assertThat(r.get("approved GET notes after client opts out")).isEqualTo(404);
        assertThat(r.get("pending GET directory")).isNotEqualTo(200);
    }
}
