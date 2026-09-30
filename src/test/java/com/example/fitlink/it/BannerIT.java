package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.it.support.TestStorage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Home-page banners (phase_bw). Client, coach and gym home pages each have
 * their own banners; only admin writes them; a home page shows only what is
 * ACTIVE, inside its window and pointing at something still open, in the
 * admin's order; delete removes the row.
 */
class BannerIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    /** A real 1×1 PNG — StoredDocumentPolicy reads its header. */
    private static final String PNG =
            "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";
    private static final String OTHER_PNG =
            "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=";

    @org.springframework.beans.factory.annotation.Autowired
    private TestStorage.Recording storage;

    private String admin;
    private String clientToken;
    private String coachToken;
    private String gymToken;
    private Long coach;
    private Long gym;

    @BeforeEach
    void accounts() {
        admin = fixtures.adminToken();
        clientToken = fixtures.tokenForClient(fixtures.client());
        coach = fixtures.coach();
        coachToken = fixtures.tokenForCoach(coach);
        gym = fixtures.gym();
        gymToken = fixtures.tokenForGymManager(gym);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private static JsonNode json(HttpReply reply) {
        try {
            return JSON.readTree(reply.body());
        } catch (Exception e) {
            throw new AssertionError("not JSON: " + reply.body(), e);
        }
    }

    private static String q(String s) {
        return s == null ? "null" : "\"" + s + "\"";
    }

    private static String body(String audience, String title, String destination, Long destinationId,
                               String status, LocalDateTime startsAt, LocalDateTime endsAt, String image) {
        return bodyIn("EN", audience, title, destination, destinationId, status, startsAt, endsAt, image);
    }

    private static String bodyIn(String language, String audience, String title, String destination,
                                 Long destinationId, String status, LocalDateTime startsAt, LocalDateTime endsAt,
                                 String image) {
        return "{\"audience\":" + q(audience) + ",\"language\":" + q(language) + ",\"title\":" + q(title)
                + ",\"description\":\"No gym, no commute.\",\"image\":" + q(image)
                + ",\"ctaText\":" + q("NONE".equals(destination) ? null : "GO")
                + ",\"destinationType\":" + q(destination) + ",\"destinationId\":" + destinationId
                + ",\"status\":" + q(status)
                + ",\"startsAt\":" + q(startsAt == null ? null : startsAt.toString())
                + ",\"endsAt\":" + q(endsAt == null ? null : endsAt.toString()) + "}";
    }

    private HttpReply create(String token, String json) {
        return post("/api/admin/banners", token, null, json);
    }

    private Long created(String audience, String title, String destination, Long destinationId) {
        return created(body(audience, title, destination, destinationId, "ACTIVE", null, null, PNG));
    }

    private Long created(String json) {
        HttpReply reply = create(admin, json);
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return json(reply).get("id").asLong();
    }

    private List<String> homeTitles(String token) {
        return homeTitles(token, null);
    }

    private List<String> homeTitles(String token, String lang) {
        HttpReply reply = httpGet("/api/banners/home" + (lang == null ? "" : "?lang=" + lang), token);
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        List<String> titles = new ArrayList<>();
        json(reply).forEach(b -> titles.add(b.get("title").asText()));
        return titles;
    }

    private long rows(Long id) {
        return jdbc.queryForObject("SELECT count(*) FROM banners WHERE id = ?", Long.class, id);
    }

    // ── create + read, per home page ──────────────────────────────────────

    @Test
    @DisplayName("each role's home page shows its own banners, several each, never another role's")
    void threeIndependentAudiences() {
        created("CLIENT", "Home Coaching", "COACH_LIST", null);
        created("CLIENT", "Padel Classes", "CLASS_LIST", null);
        created("COACH", "Sell packages", "MY_PACKAGES", null);
        created("COACH", "Get hired", "HIRING", null);
        created("GYM", "Fill your classes", "GYM_CLASSES", null);
        created("GYM", "Find coaches", "FIND_COACHES", null);

        assertThat(homeTitles(clientToken)).containsExactly("Home Coaching", "Padel Classes");
        assertThat(homeTitles(coachToken)).containsExactly("Sell packages", "Get hired");
        assertThat(homeTitles(gymToken)).containsExactly("Fill your classes", "Find coaches");
        // Admin has no home page of this kind.
        assertThat(homeTitles(admin)).isEmpty();
        // Anonymous callers get nothing.
        assertThat(httpGet("/api/banners/home", null).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("the home page returns everything needed to render and navigate")
    void responseShape() {
        Long id = created("CLIENT", "Train with a coach", "COACH_PROFILE", coach);
        JsonNode b = json(httpGet("/api/banners/home", clientToken)).get(0);
        assertThat(b.get("id").asLong()).isEqualTo(id);
        // A public R2 URL (phase_bz), not the data URL that was uploaded.
        assertThat(b.get("image").asText()).startsWith(TestStorage.PUBLIC_BASE).endsWith(".png");
        assertThat(b.get("ctaText").asText()).isEqualTo("GO");
        assertThat(b.get("destinationType").asText()).isEqualTo("COACH_PROFILE");
        assertThat(b.get("destinationId").asLong()).isEqualTo(coach);
        assertThat(b.get("displayOrder").asInt()).isEqualTo(1);
    }

    // ── language ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("an Arabic app shows only Arabic banners, an English one only English, each in its own order")
    void languages() {
        Long en1 = created(bodyIn("EN", "CLIENT", "Home Coaching", "COACH_LIST", null, "ACTIVE", null, null, PNG));
        Long ar1 = created(bodyIn("AR", "CLIENT", "تدريب منزلي", "COACH_LIST", null, "ACTIVE", null, null, PNG));
        Long ar2 = created(bodyIn("AR", "CLIENT", "صالات جديدة", "GYM_LIST", null, "ACTIVE", null, null, PNG));
        created(bodyIn("AR", "COACH", "بيع الباقات", "MY_PACKAGES", null, "ACTIVE", null, null, PNG));

        assertThat(homeTitles(clientToken, "en")).containsExactly("Home Coaching");
        assertThat(homeTitles(clientToken, null)).containsExactly("Home Coaching");
        assertThat(homeTitles(clientToken, "ar")).containsExactly("تدريب منزلي", "صالات جديدة");
        assertThat(homeTitles(clientToken, "ar-EG")).containsExactly("تدريب منزلي", "صالات جديدة");
        assertThat(homeTitles(coachToken, "en")).isEmpty();
        assertThat(homeTitles(coachToken, "ar")).containsExactly("بيع الباقات");

        // Each language is numbered and reordered on its own.
        assertThat(jdbc.queryForObject("SELECT display_order FROM banners WHERE id = ?", Integer.class, en1)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT display_order FROM banners WHERE id = ?", Integer.class, ar1)).isEqualTo(1);
        HttpReply reply = post("/api/admin/banners/reorder", admin, null,
                "{\"audience\":\"CLIENT\",\"language\":\"AR\",\"bannerIds\":[" + ar2 + "," + ar1 + "]}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        assertThat(homeTitles(clientToken, "ar")).containsExactly("صالات جديدة", "تدريب منزلي");
        assertThat(homeTitles(clientToken, "en")).containsExactly("Home Coaching");

        // Switching a banner's language moves it to the end of the other list.
        HttpReply moved = patch("/api/admin/banners/" + en1, admin,
                bodyIn("AR", "CLIENT", "Home Coaching", "COACH_LIST", null, "ACTIVE", null, null, null));
        assertThat(moved.status()).as(moved.body()).isEqualTo(200);
        assertThat(homeTitles(clientToken, "en")).isEmpty();
        assertThat(homeTitles(clientToken, "ar")).containsExactly("صالات جديدة", "تدريب منزلي", "Home Coaching");

        assertThat(create(admin, bodyIn("FR", "CLIENT", "t", "COACH_LIST", null, "ACTIVE", null, null, PNG)).status())
                .isEqualTo(400);
    }

    // ── eligibility ───────────────────────────────────────────────────────

    @Test
    @DisplayName("inactive, not-yet-started and expired banners are hidden; a live window shows")
    void eligibility() {
        LocalDateTime now = LocalDateTime.now();
        created(body("CLIENT", "inactive", "COACH_LIST", null, "INACTIVE", null, null, PNG));
        created(body("CLIENT", "future", "COACH_LIST", null, "ACTIVE", now.plusDays(1), null, PNG));
        created(body("CLIENT", "expired", "COACH_LIST", null, "ACTIVE", null, now.minusMinutes(1), PNG));
        created(body("CLIENT", "window", "COACH_LIST", null, "ACTIVE", now.minusDays(1), now.plusDays(1), PNG));

        assertThat(homeTitles(clientToken)).containsExactly("window");

        JsonNode list = json(httpGet("/api/admin/banners?audience=CLIENT", admin));
        List<String> visibility = new ArrayList<>();
        list.forEach(b -> visibility.add(b.get("title").asText() + "=" + b.get("visibility").asText()));
        assertThat(visibility).containsExactly(
                "inactive=INACTIVE", "future=SCHEDULED", "expired=EXPIRED", "window=LIVE");
    }

    @Test
    @DisplayName("a banner whose coach is later suspended disappears from the home page")
    void targetNoLongerOpen() {
        created("CLIENT", "Train with them", "COACH_PROFILE", coach);
        assertThat(homeTitles(clientToken)).containsExactly("Train with them");

        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = "
                + "(SELECT user_id FROM coach_profiles WHERE id = ?)", coach);

        assertThat(homeTitles(clientToken)).isEmpty();
        assertThat(json(httpGet("/api/admin/banners?audience=CLIENT", admin)).get(0).get("visibility").asText())
                .isEqualTo("TARGET_UNAVAILABLE");
    }

    // ── update ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("edit keeps the image when none is sent, replaces it when one is")
    void editAndReplaceImage() {
        Long id = created("CLIENT", "Old", "COACH_LIST", null);

        String originalUrl = json(httpGet("/api/admin/banners", admin)).get(0).get("image").asText();

        HttpReply edited = patch("/api/admin/banners/" + id, admin,
                body("CLIENT", "New", "GYM_LIST", null, "ACTIVE", null, null, null));
        assertThat(edited.status()).as(edited.body()).isEqualTo(200);
        assertThat(json(edited).get("title").asText()).isEqualTo("New");
        assertThat(json(edited).get("destinationType").asText()).isEqualTo("GYM_LIST");
        assertThat(json(edited).get("image").asText()).isEqualTo(originalUrl);

        // The edit form sends back the URL it loaded: nothing is re-uploaded.
        HttpReply echoed = patch("/api/admin/banners/" + id, admin,
                body("CLIENT", "New", "GYM_LIST", null, "ACTIVE", null, null, originalUrl));
        assertThat(echoed.status()).as(echoed.body()).isEqualTo(200);
        assertThat(json(echoed).get("image").asText()).isEqualTo(originalUrl);

        HttpReply replaced = patch("/api/admin/banners/" + id, admin,
                body("CLIENT", "New", "GYM_LIST", null, "ACTIVE", null, null, OTHER_PNG));
        assertThat(replaced.status()).as(replaced.body()).isEqualTo(200);
        String newUrl = json(replaced).get("image").asText();
        assertThat(newUrl).startsWith(TestStorage.PUBLIC_BASE).isNotEqualTo(originalUrl);
        // The old picture's object is gone and its row is marked deleted.
        assertThat(storage.objects).doesNotContainKey(originalUrl.substring(TestStorage.PUBLIC_BASE.length()))
                .containsKey(newUrl.substring(TestStorage.PUBLIC_BASE.length()));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM files WHERE purpose = 'BANNER' "
                + "AND deleted_at IS NOT NULL AND bytes_removed_at IS NOT NULL", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT image FROM banners WHERE id = ?", String.class, id)).isNull();
    }

    @Test
    @DisplayName("a banner picture must be uploaded, not linked from elsewhere")
    void externalImageLinkRefused() {
        Long id = created("CLIENT", "Old", "COACH_LIST", null);
        HttpReply linked = patch("/api/admin/banners/" + id, admin,
                body("CLIENT", "Old", "COACH_LIST", null, "ACTIVE", null, null, "https://example.com/a.png"));
        assertThat(linked.status()).as(linked.body()).isEqualTo(400);
    }

    @Test
    @DisplayName("deleting a banner removes its picture from storage")
    void deleteRemovesTheObject() {
        Long id = created("CLIENT", "Gone", "COACH_LIST", null);
        String url = json(httpGet("/api/admin/banners", admin)).get(0).get("image").asText();
        assertThat(delete("/api/admin/banners/" + id, admin).status()).isEqualTo(204);
        assertThat(storage.objects).doesNotContainKey(url.substring(TestStorage.PUBLIC_BASE.length()));
    }

    @Test
    @DisplayName("deactivate hides it and keeps it; activate brings it back")
    void statusToggle() {
        Long id = created("GYM", "Promo", "GYM_REVENUE", null);
        assertThat(patch("/api/admin/banners/" + id + "/status", admin, "{\"status\":\"INACTIVE\"}").status())
                .isEqualTo(200);
        assertThat(homeTitles(gymToken)).isEmpty();
        assertThat(rows(id)).isEqualTo(1);

        assertThat(patch("/api/admin/banners/" + id + "/status", admin, "{\"status\":\"ACTIVE\"}").status())
                .isEqualTo(200);
        assertThat(homeTitles(gymToken)).containsExactly("Promo");
    }

    @Test
    @DisplayName("reordering one home page leaves the others' order alone")
    void independentOrdering() {
        Long a = created("COACH", "A", "MY_PACKAGES", null);
        Long b = created("COACH", "B", "MY_PACKAGES", null);
        Long c = created("COACH", "C", "MY_PACKAGES", null);
        created("GYM", "G1", "GYM_CLASSES", null);
        created("GYM", "G2", "GYM_CLASSES", null);

        HttpReply reply = post("/api/admin/banners/reorder", admin, null,
                "{\"audience\":\"COACH\",\"language\":\"EN\",\"bannerIds\":[" + c + "," + a + "," + b + "]}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);

        assertThat(homeTitles(coachToken)).containsExactly("C", "A", "B");
        assertThat(homeTitles(gymToken)).containsExactly("G1", "G2");

        // A stale list (missing one) is refused, not half-applied.
        HttpReply stale = post("/api/admin/banners/reorder", admin, null,
                "{\"audience\":\"COACH\",\"language\":\"EN\",\"bannerIds\":[" + a + "," + b + "]}");
        assertThat(stale.status()).isEqualTo(400);
        assertThat(homeTitles(coachToken)).containsExactly("C", "A", "B");
    }

    // ── delete ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("delete removes the row and its image; it is gone everywhere")
    void permanentDelete() {
        Long id = created("CLIENT", "Gone soon", "COACH_LIST", null);
        HttpReply reply = delete("/api/admin/banners/" + id, admin);
        assertThat(reply.status()).isEqualTo(204);

        assertThat(rows(id)).isZero();
        assertThat(homeTitles(clientToken)).isEmpty();
        assertThat(json(httpGet("/api/admin/banners", admin))).isEmpty();
        assertThat(delete("/api/admin/banners/" + id, admin).status()).isEqualTo(404);
    }

    // ── authorization ─────────────────────────────────────────────────────

    @Test
    @DisplayName("no client, coach or gym can create, edit, toggle, reorder, delete or list")
    void adminOnly() {
        Long id = created("CLIENT", "Mine", "COACH_LIST", null);
        String json = body("CLIENT", "Hijack", "COACH_LIST", null, "ACTIVE", null, null, PNG);
        for (String token : List.of(clientToken, coachToken, gymToken)) {
            assertThat(create(token, json).status()).isEqualTo(403);
            assertThat(patch("/api/admin/banners/" + id, token, json).status()).isEqualTo(403);
            assertThat(patch("/api/admin/banners/" + id + "/status", token, "{\"status\":\"INACTIVE\"}").status())
                    .isEqualTo(403);
            assertThat(post("/api/admin/banners/reorder", token, null,
                    "{\"audience\":\"CLIENT\",\"language\":\"EN\",\"bannerIds\":[" + id + "]}").status()).isEqualTo(403);
            assertThat(delete("/api/admin/banners/" + id, token).status()).isEqualTo(403);
            assertThat(httpGet("/api/admin/banners", token).status()).isEqualTo(403);
        }
        assertThat(homeTitles(clientToken)).containsExactly("Mine");
    }

    // ── validation + destinations ─────────────────────────────────────────

    @Test
    @DisplayName("each record destination opens a real, open record; list destinations need none")
    void destinations() {
        Long cls = fixtures.classSchedule(gym, 10);
        created("CLIENT", "coach list", "COACH_LIST", null);
        created("CLIENT", "coach", "COACH_PROFILE", coach);
        created("CLIENT", "gym list", "GYM_LIST", null);
        created("CLIENT", "gym", "GYM_PROFILE", gym);
        created("CLIENT", "class list", "CLASS_LIST", null);
        Long classBanner = created("CLIENT", "class", "CLASS_DETAILS", cls);

        assertThat(homeTitles(clientToken))
                .containsExactly("coach list", "coach", "gym list", "gym", "class list", "class");
        JsonNode home = json(httpGet("/api/banners/home", clientToken));
        home.forEach(b -> {
            if (b.get("id").asLong() == classBanner) assertThat(b.get("gymId").asLong()).isEqualTo(gym);
        });

        // A list destination drops any id sent with it.
        Long listed = created("CLIENT", "stray id", "GYM_LIST", 999L);
        assertThat(jdbc.queryForObject("SELECT destination_id FROM banners WHERE id = ?", Long.class, listed))
                .isNull();
    }

    @Test
    @DisplayName("bad input is refused with a reason")
    void validation() {
        LocalDateTime now = LocalDateTime.now();
        Long pending = fixtures.pendingGym();
        // missing record / record that is not open / wrong kind of id
        assertThat(create(admin, body("CLIENT", "t", "COACH_PROFILE", null, "ACTIVE", null, null, PNG)).status())
                .isEqualTo(400);
        assertThat(create(admin, body("CLIENT", "t", "COACH_PROFILE", 987654L, "ACTIVE", null, null, PNG)).status())
                .isEqualTo(400);
        assertThat(create(admin, body("CLIENT", "t", "GYM_PROFILE", pending, "ACTIVE", null, null, PNG)).status())
                .isEqualTo(400);
        // destination from another role's app
        assertThat(create(admin, body("COACH", "t", "COACH_LIST", null, "ACTIVE", null, null, PNG)).status())
                .isEqualTo(400);
        assertThat(create(admin, body("CLIENT", "t", "EARNINGS", null, "ACTIVE", null, null, PNG)).status())
                .isEqualTo(400);
        // end before start
        assertThat(create(admin, body("CLIENT", "t", "COACH_LIST", null, "ACTIVE",
                now.plusDays(2), now.plusDays(1), PNG)).status()).isEqualTo(400);
        // no image / not an image / unknown enums / blank and too-long title
        assertThat(create(admin, body("CLIENT", "t", "COACH_LIST", null, "ACTIVE", null, null, null)).status())
                .isEqualTo(400);
        assertThat(create(admin, body("CLIENT", "t", "COACH_LIST", null, "ACTIVE", null, null,
                "data:application/pdf;base64,JVBERi0xLjQK")).status()).isEqualTo(400);
        assertThat(create(admin, body("CLIENT", "t", "COACH_LIST", null, "ACTIVE", null, null,
                "data:image/png;base64,/9j/4AAQSkZJRg==")).status()).isEqualTo(409);
        assertThat(create(admin, body("ADMIN", "t", "NONE", null, "ACTIVE", null, null, PNG)).status())
                .isEqualTo(400);
        assertThat(create(admin, body("CLIENT", "t", "NOWHERE", null, "ACTIVE", null, null, PNG)).status())
                .isEqualTo(400);
        assertThat(create(admin, body("CLIENT", "t", "COACH_LIST", null, "LIVE", null, null, PNG)).status())
                .isEqualTo(400);
        assertThat(create(admin, body("CLIENT", " ", "COACH_LIST", null, "ACTIVE", null, null, PNG)).status())
                .isEqualTo(400);
        assertThat(create(admin, body("CLIENT", "x".repeat(81), "COACH_LIST", null, "ACTIVE", null, null, PNG))
                .status()).isEqualTo(400);
        // a button needs text
        assertThat(create(admin, "{\"audience\":\"CLIENT\",\"language\":\"EN\",\"title\":\"t\",\"image\":\"" + PNG
                + "\",\"destinationType\":\"COACH_LIST\",\"status\":\"ACTIVE\"}").status()).isEqualTo(400);
        assertThat(json(httpGet("/api/admin/banners", admin))).isEmpty();

        // NONE: an announcement, no button
        Long none = created(body("GYM", "Heads up", "NONE", null, "ACTIVE", null, null, PNG));
        assertThat(jdbc.queryForObject("SELECT cta_text FROM banners WHERE id = ?", String.class, none)).isNull();
    }

    @Test
    @DisplayName("the admin picker finds open coaches, gyms and upcoming classes")
    void targetSearch() {
        Long cls = fixtures.classSchedule(gym, 5);
        assertThat(json(httpGet("/api/admin/banners/targets?destinationType=COACH_PROFILE", admin)).findValues("id")
                .stream().map(JsonNode::asLong).toList()).contains(coach);
        assertThat(json(httpGet("/api/admin/banners/targets?destinationType=GYM_PROFILE", admin)).findValues("id")
                .stream().map(JsonNode::asLong).toList()).contains(gym);
        assertThat(json(httpGet("/api/admin/banners/targets?destinationType=CLASS_DETAILS", admin)).findValues("id")
                .stream().map(JsonNode::asLong).toList()).contains(cls);
        assertThat(httpGet("/api/admin/banners/targets?destinationType=COACH_LIST", admin).status()).isEqualTo(400);
        assertThat(httpGet("/api/admin/banners/targets?destinationType=COACH_PROFILE", clientToken).status())
                .isEqualTo(403);
    }
}
