package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.it.support.TestStorage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The 360° gym tour (phase_cb). Only admin writes a tour; clients and coaches
 * see it only once PUBLISHED; the gym's own manager and admin see a draft; a
 * hotspot joins two areas of the same gym; publishing refuses an incomplete
 * tour; panoramas go to R2 and leave it when their area goes.
 */
class GymTourIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PANORAMA = png(2048, 1024);
    private static final String THUMB = png(256, 128);

    @org.springframework.beans.factory.annotation.Autowired
    private TestStorage.Recording storage;

    private String admin;
    private String clientToken;
    private String coachToken;
    private String gymToken;
    private String otherGymToken;
    private Long gym;
    private Long otherGym;

    @BeforeEach
    void accounts() {
        admin = fixtures.adminToken();
        clientToken = fixtures.tokenForClient(fixtures.client());
        coachToken = fixtures.tokenForCoach(fixtures.coach());
        gym = fixtures.gym();
        gymToken = fixtures.tokenForGymManager(gym);
        otherGym = fixtures.gym();
        otherGymToken = fixtures.tokenForGymManager(otherGym);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private static String png(int width, int height) {
        try {
            BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static JsonNode json(HttpReply reply) {
        try {
            return JSON.readTree(reply.body());
        } catch (Exception e) {
            throw new AssertionError("not JSON: " + reply.body(), e);
        }
    }

    /** One shared client, like the base's. */
    private static final java.net.http.HttpClient HTTP = java.net.http.HttpClient.newHttpClient();

    private HttpReply put(String path, String token, String json) {
        try {
            var r = HTTP.send(java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .PUT(java.net.http.HttpRequest.BodyPublishers.ofString(json)).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private String base(Long gymId) {
        return "/api/admin/gyms/" + gymId + "/tour";
    }

    private HttpReply addArea(String token, Long gymId, String name, String panorama) {
        return post(base(gymId) + "/areas", token, null,
                "{\"areaName\":\"" + name + "\",\"panoramaImage\":\"" + panorama
                        + "\",\"thumbnailImage\":\"" + THUMB + "\"}");
    }

    /** Adds an area as admin and returns its id. */
    private Long area(Long gymId, String name) {
        HttpReply reply = addArea(admin, gymId, name, PANORAMA);
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        for (JsonNode a : json(reply).get("areas")) {
            if (a.get("areaName").asText().equals(name)) return a.get("id").asLong();
        }
        throw new AssertionError("area not in reply");
    }

    private HttpReply link(String token, Long gymId, Long from, Long to, double yaw, double pitch, String label) {
        return post(base(gymId) + "/areas/" + from + "/links", token, null,
                "{\"toAreaId\":" + to + ",\"yaw\":" + yaw + ",\"pitch\":" + pitch
                        + (label == null ? "" : ",\"label\":\"" + label + "\"") + "}");
    }

    private HttpReply publish(String token, Long gymId) {
        return post(base(gymId) + "/publish", token, null, "{}");
    }

    private HttpReply viewerGet(String token, Long gymId) {
        return httpGet("/api/gyms/" + gymId + "/tour", token);
    }

    private JsonNode areaIn(JsonNode tour, Long areaId) {
        for (JsonNode a : tour.get("areas")) if (a.get("id").asLong() == areaId) return a;
        throw new AssertionError("area " + areaId + " not in tour");
    }

    // ── the whole walk-through ────────────────────────────────────────────

    @Test
    @DisplayName("admin builds a five-area tour, publishes it, and a client walks it")
    void mainGymTour() {
        Long entrance = area(gym, "Entrance");
        Long reception = area(gym, "Reception");
        Long mainFloor = area(gym, "Main Floor");
        Long weights = area(gym, "Free Weights");
        Long cardio = area(gym, "Cardio Area");
        long[][] edges = {
                {entrance, reception}, {reception, entrance}, {reception, mainFloor}, {mainFloor, reception},
                {mainFloor, weights}, {weights, mainFloor}, {mainFloor, cardio}, {cardio, mainFloor}};
        for (long[] e : edges) {
            HttpReply r = link(admin, gym, e[0], e[1], 1.0, -0.3, null);
            assertThat(r.status()).as(r.body()).isEqualTo(201);
        }

        // Still a draft: nobody outside sees it.
        assertThat(viewerGet(clientToken, gym).status()).isEqualTo(404);
        assertThat(viewerGet(coachToken, gym).status()).isEqualTo(404);

        HttpReply published = publish(admin, gym);
        assertThat(published.status()).as(published.body()).isEqualTo(200);
        assertThat(json(published).get("status").asText()).isEqualTo("PUBLISHED");

        HttpReply seen = viewerGet(clientToken, gym);
        assertThat(seen.status()).as(seen.body()).isEqualTo(200);
        JsonNode tour = json(seen);
        assertThat(tour.get("startAreaId").asLong()).isEqualTo(entrance);   // the first area uploaded
        assertThat(tour.get("areas")).hasSize(5);
        JsonNode main = areaIn(tour, mainFloor);
        List<Long> targets = new ArrayList<>();
        main.get("links").forEach(l -> targets.add(l.get("toAreaId").asLong()));
        assertThat(targets).containsExactlyInAnyOrder(reception, weights, cardio);
        assertThat(main.get("panoramaUrl").asText()).startsWith(TestStorage.PUBLIC_BASE);
        assertThat(main.get("thumbnailUrl").asText()).startsWith(TestStorage.PUBLIC_BASE);
        assertThat(viewerGet(coachToken, gym).status()).isEqualTo(200);
    }

    // ── who may write ─────────────────────────────────────────────────────

    @Test
    @DisplayName("only admin writes a tour — not the gym itself, another gym, a coach or a client")
    void onlyAdminWrites() {
        for (String token : List.of(gymToken, otherGymToken, coachToken, clientToken)) {
            assertThat(addArea(token, gym, "Lobby", PANORAMA).status()).isEqualTo(403);
        }
        Long lobby = area(gym, "Lobby");
        Long pool = area(gym, "Pool");
        for (String token : List.of(gymToken, otherGymToken, coachToken, clientToken)) {
            assertThat(link(token, gym, lobby, pool, 0, 0, null).status()).isEqualTo(403);
            assertThat(publish(token, gym).status()).isEqualTo(403);
            assertThat(delete(base(gym) + "/areas/" + lobby, token).status()).isEqualTo(403);
            assertThat(httpGet(base(gym), token).status()).isEqualTo(403);
        }
        assertThat(addArea(null, gym, "Lobby", PANORAMA).status()).isIn(401, 403);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM gym_areas WHERE gym_id = ?", Long.class, gym))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("the old gym-writable /areas routes are gone")
    void oldRoutesGone() {
        HttpReply r = post("/api/gyms/" + gym + "/areas", gymToken, null,
                "{\"areaName\":\"Lobby\",\"panoramaImage\":\"" + PANORAMA + "\"}");
        assertThat(r.status()).isIn(403, 404, 405);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM gym_areas", Long.class)).isZero();
    }

    // ── who may read ──────────────────────────────────────────────────────

    @Test
    @DisplayName("a draft is seen by admin and the gym's own manager only; unpublishing hides it again")
    void draftVisibility() {
        area(gym, "Lobby");
        assertThat(viewerGet(gymToken, gym).status()).isEqualTo(200);
        assertThat(json(viewerGet(gymToken, gym)).get("status").asText()).isEqualTo("DRAFT");
        assertThat(viewerGet(admin, gym).status()).isEqualTo(200);
        assertThat(viewerGet(otherGymToken, gym).status()).isEqualTo(404);
        assertThat(viewerGet(clientToken, gym).status()).isEqualTo(404);

        assertThat(publish(admin, gym).status()).isEqualTo(200);
        assertThat(viewerGet(otherGymToken, gym).status()).isEqualTo(200);
        assertThat(viewerGet(clientToken, gym).status()).isEqualTo(200);

        assertThat(post(base(gym) + "/unpublish", admin, null, "{}").status()).isEqualTo(200);
        assertThat(viewerGet(clientToken, gym).status()).isEqualTo(404);
        assertThat(viewerGet(gymToken, gym).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("a gym with no tour answers 404 to visitors and an empty draft to admin")
    void noTour() {
        assertThat(viewerGet(clientToken, gym).status()).isEqualTo(404);
        assertThat(viewerGet(gymToken, gym).status()).isEqualTo(404);
        HttpReply editor = httpGet(base(gym), admin);
        assertThat(editor.status()).isEqualTo(200);
        assertThat(json(editor).get("areas")).isEmpty();
        assertThat(json(editor).get("status").asText()).isEqualTo("DRAFT");
        assertThat(httpGet(base(999_999L), admin).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("two first uploads at once make one tour, not a constraint error")
    void firstUploadRace() {
        List<Attempt<Integer>> attempts = race(2, () -> addArea(admin, gym, "Area " + Thread.currentThread().getId(), PANORAMA).status());
        assertThat(attempts).allMatch(a -> a.value() != null && a.value() == 201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM gym_tours WHERE gym_id = ?", Long.class, gym)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM gym_areas WHERE gym_id = ?", Long.class, gym)).isEqualTo(2);
    }

    // ── hotspots ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("a hotspot can't cross gyms, point at itself, or double up; its angles are checked")
    void linkRules() {
        Long lobby = area(gym, "Lobby");
        Long pool = area(gym, "Pool");
        Long elsewhere = area(otherGym, "Elsewhere");

        assertThat(link(admin, gym, lobby, elsewhere, 0, 0, null).status()).isEqualTo(404);
        assertThat(link(admin, otherGym, lobby, pool, 0, 0, null).status()).isEqualTo(404);
        assertThat(link(admin, gym, lobby, lobby, 0, 0, null).status()).isEqualTo(400);
        assertThat(link(admin, gym, lobby, pool, 0, 2.0, null).status()).isEqualTo(400);
        assertThat(link(admin, gym, lobby, pool, Double.NaN, 0, null).status()).isEqualTo(400);

        HttpReply ok = link(admin, gym, lobby, pool, -Math.PI / 2, -0.2, "To the pool");
        assertThat(ok.status()).as(ok.body()).isEqualTo(201);
        JsonNode hotspot = areaIn(json(ok), lobby).get("links").get(0);
        assertThat(hotspot.get("yaw").asDouble()).isCloseTo(3 * Math.PI / 2, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(hotspot.get("label").asText()).isEqualTo("To the pool");

        assertThat(link(admin, gym, lobby, pool, 1, 0, null).status()).isEqualTo(409);

        // Moving it: new position, same destination.
        long linkId = hotspot.get("id").asLong();
        HttpReply moved = put(base(gym) + "/areas/" + lobby + "/links/" + linkId, admin,
                "{\"toAreaId\":" + pool + ",\"yaw\":0.5,\"pitch\":0.1}");
        assertThat(moved.status()).as(moved.body()).isEqualTo(200);
        JsonNode after = areaIn(json(moved), lobby).get("links").get(0);
        assertThat(after.get("yaw").asDouble()).isEqualTo(0.5);
        assertThat(after.has("label") && !after.get("label").isNull()).isFalse();

        // A link id reached through the wrong area is not found.
        assertThat(delete(base(gym) + "/areas/" + pool + "/links/" + linkId, admin).status()).isEqualTo(404);
        assertThat(delete(base(gym) + "/areas/" + lobby + "/links/" + linkId, admin).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("'with the way back' draws the return arrow behind the visitor, once")
    void wayBack() {
        Long lobby = area(gym, "Lobby");
        Long pool = area(gym, "Pool");
        Long gymFloor = area(gym, "Gym Floor");
        HttpReply r = post(base(gym) + "/areas/" + lobby + "/links", admin, null,
                "{\"toAreaId\":" + pool + ",\"yaw\":0.5,\"pitch\":-0.3,\"withReturn\":true}");
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        JsonNode back = areaIn(json(r), pool).get("links").get(0);
        assertThat(back.get("toAreaId").asLong()).isEqualTo(lobby);
        assertThat(back.get("yaw").asDouble()).isCloseTo(0.5 + Math.PI, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(back.get("pitch").asDouble()).isEqualTo(-0.3);

        // A destination that already leads back keeps its own arrow.
        assertThat(link(admin, gym, gymFloor, lobby, 2.0, 0, "Exit").status()).isEqualTo(201);
        HttpReply again = post(base(gym) + "/areas/" + lobby + "/links", admin, null,
                "{\"toAreaId\":" + gymFloor + ",\"yaw\":1,\"pitch\":0,\"withReturn\":true}");
        assertThat(again.status()).as(again.body()).isEqualTo(201);
        JsonNode floorLinks = areaIn(json(again), gymFloor).get("links");
        assertThat(floorLinks).hasSize(1);
        assertThat(floorLinks.get(0).get("label").asText()).isEqualTo("Exit");

        // Without the flag, only the one arrow.
        Long cardio = area(gym, "Cardio");
        HttpReply plain = link(admin, gym, lobby, cardio, 3, 0, null);
        assertThat(areaIn(json(plain), cardio).get("links")).isEmpty();
    }

    // ── panoramas ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("a panorama must be 2:1 and wide enough; a real one lands in R2 as a public file")
    void panoramaValidation() {
        assertThat(addArea(admin, gym, "Square", png(2048, 2048)).status()).isEqualTo(400);
        assertThat(addArea(admin, gym, "Tiny", png(1024, 512)).status()).isEqualTo(400);
        assertThat(addArea(admin, gym, "Link", "https://example.com/pano.jpg").status()).isIn(400, 409);
        // WebP's size can't be read here, so its shape can't be checked: refused.
        assertThat(addArea(admin, gym, "WebP", "data:image/webp;base64,UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA").status())
                .isIn(400, 409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM gym_areas", Long.class)).isZero();

        int before = storage.objects.size();
        // The recording store is shared by every IT in the Spring context and
        // holds what other classes left (e.g. a coach's private certificate),
        // so only this area's own objects are checked for visibility.
        java.util.Set<String> earlier = new java.util.HashSet<>(storage.objects.keySet());
        Long lobby = area(gym, "Lobby");
        assertThat(storage.objects.size()).isEqualTo(before + 2);   // panorama + thumbnail
        assertThat(storage.objects.entrySet()).filteredOn(e -> !earlier.contains(e.getKey()))
                .hasSize(2).allMatch(e -> e.getValue().visibility().name().equals("PUBLIC"));

        // Replacing the panorama replaces its thumbnail and removes both old objects.
        String panoramaUrl = areaIn(json(httpGet(base(gym), admin)), lobby).get("panoramaUrl").asText();
        HttpReply replaced = patch(base(gym) + "/areas/" + lobby, admin,
                "{\"panoramaImage\":\"" + png(4096, 2048) + "\",\"thumbnailImage\":\"" + THUMB + "\"}");
        assertThat(replaced.status()).as(replaced.body()).isEqualTo(200);
        assertThat(areaIn(json(replaced), lobby).get("panoramaUrl").asText()).isNotEqualTo(panoramaUrl);
        assertThat(storage.objects.size()).isEqualTo(before + 2);

        // Deleting the area removes its objects.
        assertThat(delete(base(gym) + "/areas/" + lobby, admin).status()).isEqualTo(200);
        assertThat(storage.objects.size()).isEqualTo(before);
    }

    @Test
    @DisplayName("rename and the opening view are saved; the view's yaw is folded into [0, 2π)")
    void areaEdits() {
        Long lobby = area(gym, "Lobby");
        HttpReply r = patch(base(gym) + "/areas/" + lobby, admin,
                "{\"areaName\":\"Front Desk\",\"initialYaw\":7.0,\"initialPitch\":-0.4}");
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        JsonNode a = areaIn(json(r), lobby);
        assertThat(a.get("areaName").asText()).isEqualTo("Front Desk");
        assertThat(a.get("initialYaw").asDouble()).isCloseTo(7.0 - 2 * Math.PI, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(a.get("initialPitch").asDouble()).isEqualTo(-0.4);
        assertThat(patch(base(gym) + "/areas/" + lobby, admin, "{\"initialPitch\":3}").status()).isEqualTo(400);
        assertThat(patch(base(otherGym) + "/areas/" + lobby, admin, "{\"areaName\":\"X\"}").status()).isEqualTo(404);
    }

    // ── publishing ────────────────────────────────────────────────────────

    @Test
    @DisplayName("publishing refuses a tour with no areas; deleting the last area takes a tour back to draft")
    void publishRules() {
        assertThat(publish(admin, gym).status()).isEqualTo(404);                // no tour at all

        Long lobby = area(gym, "Lobby");
        Long pool = area(gym, "Pool");
        link(admin, gym, lobby, pool, 0, 0, null);
        link(admin, gym, pool, lobby, Math.PI, 0, null);
        assertThat(publish(admin, gym).status()).isEqualTo(200);

        // Deleting the start area moves the start to the next one; still published.
        HttpReply afterLobby = delete(base(gym) + "/areas/" + lobby, admin);
        assertThat(json(afterLobby).get("startAreaId").asLong()).isEqualTo(pool);
        assertThat(json(afterLobby).get("status").asText()).isEqualTo("PUBLISHED");

        HttpReply afterPool = delete(base(gym) + "/areas/" + pool, admin);
        assertThat(json(afterPool).get("status").asText()).isEqualTo("DRAFT");
        assertThat(viewerGet(clientToken, gym).status()).isEqualTo(404);
        assertThat(publish(admin, gym).status()).isEqualTo(409);
    }

    private static long linkId(JsonNode tour, Long from, Long to) {
        for (JsonNode a : tour.get("areas")) {
            if (a.get("id").asLong() != from) continue;
            for (JsonNode l : a.get("links")) if (l.get("toAreaId").asLong() == to) return l.get("id").asLong();
        }
        throw new AssertionError("no arrow " + from + " → " + to);
    }

    @Test
    @DisplayName("publishing needs every area walkable from the start; a published tour can't be cut off")
    void connectedRule() {
        Long entrance = area(gym, "Entrance");
        Long reception = area(gym, "Reception");
        Long cardio = area(gym, "Cardio");
        link(admin, gym, entrance, reception, 0, 0, null);

        HttpReply refused = publish(admin, gym);
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body()).contains("Cardio").doesNotContain("Reception");
        assertThat(json(httpGet(base(gym), admin)).get("status").asText()).isEqualTo("DRAFT");

        // One-way arrows are enough: Entrance → Reception → Cardio.
        JsonNode tour = json(link(admin, gym, reception, cardio, 1, 0, null));
        assertThat(publish(admin, gym).status()).isEqualTo(200);

        // Live edits that would strand a reachable area are refused, and change nothing.
        long toReception = linkId(tour, entrance, reception);
        long toCardio = linkId(tour, reception, cardio);
        assertThat(delete(base(gym) + "/areas/" + reception + "/links/" + toCardio, admin).status()).isEqualTo(409);
        assertThat(delete(base(gym) + "/areas/" + entrance + "/links/" + toReception, admin).status()).isEqualTo(409);
        assertThat(put(base(gym) + "/areas/" + entrance + "/links/" + toReception, admin,
                "{\"toAreaId\":" + cardio + ",\"yaw\":0,\"pitch\":0}").status()).isEqualTo(409);
        assertThat(put(base(gym) + "/start", admin, "{\"areaId\":" + cardio + "}").status()).isEqualTo(409);
        int objects = storage.objects.size();
        assertThat(delete(base(gym) + "/areas/" + reception, admin).status()).isEqualTo(409);
        assertThat(storage.objects.size()).isEqualTo(objects);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM gym_area_links l JOIN gym_areas a ON a.id = l.from_area_id"
                + " WHERE a.gym_id = ?", Long.class, gym)).isEqualTo(2);

        // With a second way in, the middle area may go.
        assertThat(link(admin, gym, entrance, cardio, 2, 0, null).status()).isEqualTo(201);
        HttpReply gone = delete(base(gym) + "/areas/" + reception, admin);
        assertThat(gone.status()).as(gone.body()).isEqualTo(200);
        assertThat(json(gone).get("status").asText()).isEqualTo("PUBLISHED");

        // A new area added live is unreachable until linked; it blocks nothing else.
        Long pool = area(gym, "Pool");
        HttpReply now = httpGet(base(gym), admin);
        assertThat(json(now).get("status").asText()).isEqualTo("PUBLISHED");
        long entranceToCardio = linkId(json(now), entrance, cardio);
        assertThat(delete(base(gym) + "/areas/" + entrance + "/links/" + entranceToCardio, admin).status()).isEqualTo(409);
        assertThat(link(admin, gym, cardio, pool, 0, 0, null).status()).isEqualTo(201);

        // A draft can be reworked freely, and is then refused at publish again.
        assertThat(post(base(gym) + "/unpublish", admin, null, "{}").status()).isEqualTo(200);
        assertThat(delete(base(gym) + "/areas/" + entrance + "/links/" + entranceToCardio, admin).status()).isEqualTo(200);
        assertThat(publish(admin, gym).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("the start area is chosen by admin and must be in this gym")
    void startArea() {
        area(gym, "Lobby");
        Long pool = area(gym, "Pool");
        Long elsewhere = area(otherGym, "Elsewhere");
        assertThat(put(base(gym) + "/start", admin, "{\"areaId\":" + elsewhere + "}").status()).isEqualTo(404);
        HttpReply r = put(base(gym) + "/start", admin, "{\"areaId\":" + pool + "}");
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(json(r).get("startAreaId").asLong()).isEqualTo(pool);
    }

    @Test
    @DisplayName("deleting the tour removes every area, arrow and object")
    void deleteTour() {
        int before = storage.objects.size();
        Long lobby = area(gym, "Lobby");
        Long pool = area(gym, "Pool");
        link(admin, gym, lobby, pool, 0, 0, null);
        assertThat(publish(admin, gym).status()).isEqualTo(200);

        assertThat(delete(base(gym), admin).status()).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM gym_areas WHERE gym_id = ?", Long.class, gym)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM gym_tours WHERE gym_id = ?", Long.class, gym)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM gym_area_links", Long.class)).isZero();
        assertThat(storage.objects.size()).isEqualTo(before);
        assertThat(viewerGet(clientToken, gym).status()).isEqualTo(404);
    }
}
