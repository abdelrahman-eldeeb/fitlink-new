package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Live push (LiveEventHub): a package message reaches the other person's open
 * stream the moment it is committed, the sender's other devices get their own
 * copy, nobody else hears anything, a refused send pushes nothing, and revoking
 * a session ends its stream.
 *
 * <p>Streams are opened over real HTTP with the bearer header, exactly as the
 * app does, and read line by line on a background thread.
 */
class LiveEventsIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.fitlink.messaging.service.MessageRateLimiter rateLimiter;

    /** One open stream: its events as they arrive, and whether it has ended. */
    private final class Listener {
        final BlockingQueue<String[]> events = new LinkedBlockingQueue<>();
        volatile boolean ended;
        final Thread reader;
        final Stream<String> lines;

        Listener(String token) throws Exception {
            HttpResponse<Stream<String>> r = HTTP.send(HttpRequest.newBuilder()
                            .uri(URI.create("http://localhost:" + port + "/api/events/stream"))
                            .header("Authorization", "Bearer " + token)
                            .header("Accept", "text/event-stream").GET().build(),
                    HttpResponse.BodyHandlers.ofLines());
            assertThat(r.statusCode()).isEqualTo(200);
            lines = r.body();
            reader = new Thread(() -> {
                String name = null;
                try {
                    for (String line : (Iterable<String>) lines::iterator) {
                        if (line.startsWith("event:")) name = line.substring(6).trim();
                        else if (line.startsWith("data:") && name != null) {
                            events.add(new String[]{name, line.substring(5).trim()});
                            name = null;
                        }
                    }
                } catch (Exception ignored) {
                    // closed by the test
                } finally {
                    ended = true;
                }
            });
            reader.setDaemon(true);
            reader.start();
            assertThat(next("ready", 5)).as("connected").isNotNull();
        }

        /** Arrived but not yet asked for — events of different names may come
         *  in either order, and asking for one must not lose the other. */
        final List<String[]> held = new ArrayList<>();

        /** The next event with this name within the time; others are kept. */
        JsonNode next(String name, int seconds) throws Exception {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            while (true) {
                for (int i = 0; i < held.size(); i++) {
                    if (held.get(i)[0].equals(name)) return JSON.readTree(held.remove(i)[1]);
                }
                if (System.nanoTime() >= deadline) return null;
                String[] e = events.poll(50, TimeUnit.MILLISECONDS);
                if (e != null) held.add(e);
            }
        }

        void close() {
            lines.close();
        }
    }

    private final List<Listener> open = new ArrayList<>();

    private Listener listen(String token) throws Exception {
        Listener l = new Listener(token);
        open.add(l);
        return l;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.fitlink.common.realtime.LiveEventHub hub;

    @AfterEach
    void closeStreams() {
        open.forEach(Listener::close);
        hub.closeAll();
    }

    private Long client;
    private Long coach;
    private String clientToken;
    private String coachToken;
    private Long conversation;
    private Long clientPackage;

    @BeforeEach
    void aConversation() throws Exception {
        rateLimiter.clear();
        client = fixtures.client();
        coach = fixtures.coach();
        clientToken = fixtures.tokenForClient(client);
        coachToken = fixtures.tokenForCoach(coach);
        var bought = post("/api/client-packages/purchase", clientToken, null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":"
                        + fixtures.coachPackage(coach, new BigDecimal("800.00")) + ",\"paymentMethod\":\"VISA\"}");
        assertThat(bought.status()).as(bought.body()).isEqualTo(201);
        clientPackage = JSON.readTree(bought.body()).get("id").asLong();
        var opened = post("/api/client-packages/" + clientPackage + "/conversation", clientToken, null, "{}");
        conversation = JSON.readTree(opened.body()).get("id").asLong();
    }

    private HttpReply send(String token, String text) {
        return post("/api/conversations/" + conversation + "/messages", token, null,
                "{\"content\":\"" + text + "\"}");
    }

    @Test
    @DisplayName("No token, no stream")
    void anonymousRefused() {
        assertThat(httpGet("/api/events/stream", null).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Client → coach: the coach's stream gets the message and a notification at once; strangers get nothing")
    void deliveredLive() throws Exception {
        Listener coachDevice = listen(coachToken);
        Listener clientOtherDevice = listen(fixtures.tokenForClient(client));
        Listener stranger = listen(fixtures.tokenForClient(fixtures.client()));

        long start = System.nanoTime();
        assertThat(send(clientToken, "live hello").status()).isEqualTo(201);

        JsonNode received = coachDevice.next("message", 3);
        assertThat(received).as("pushed to the coach").isNotNull();
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).as("well under a poll").isLessThan(2000);
        assertThat(received.get("conversationId").asLong()).isEqualTo(conversation);
        assertThat(received.get("content").asText()).isEqualTo("live hello");
        assertThat(received.get("mine").asBoolean()).isFalse();
        assertThat(coachDevice.next("notification", 3)).as("the bell too").isNotNull();

        JsonNode echo = clientOtherDevice.next("message", 3);
        assertThat(echo).as("the sender's other device").isNotNull();
        assertThat(echo.get("mine").asBoolean()).isTrue();
        assertThat(clientOtherDevice.next("notification", 1)).as("no notification for one's own message").isNull();

        assertThat(stranger.next("message", 1)).isNull();
        assertThat(stranger.next("notification", 1)).isNull();
    }

    @Test
    @DisplayName("Coach → client, both ways live")
    void otherDirection() throws Exception {
        Listener clientDevice = listen(clientToken);
        assertThat(send(coachToken, "see you at six").status()).isEqualTo(201);
        JsonNode received = clientDevice.next("message", 3);
        assertThat(received).isNotNull();
        assertThat(received.get("senderRole").asText()).isEqualTo("COACH");
        assertThat(received.get("mine").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("A refused send pushes nothing")
    void refusedSendIsSilent() throws Exception {
        Listener coachDevice = listen(coachToken);
        jdbc.update("UPDATE client_packages SET expires_at = now() - interval '1 minute' WHERE id = ?", clientPackage);
        assertThat(send(clientToken, "too late").status()).isEqualTo(409);
        assertThat(coachDevice.next("message", 1)).isNull();
        assertThat(coachDevice.next("notification", 1)).isNull();
    }

    @Test
    @DisplayName("Signing out ends that device's stream; suspension ends all of them")
    void revocationEndsStreams() throws Exception {
        String coachSecond = fixtures.tokenForCoach(coach);
        Listener first = listen(coachToken);
        Listener second = listen(coachSecond);

        assertThat(post("/api/auth/logout", coachToken, null, "{}").status()).isIn(200, 204);
        awaitEnded(first);
        assertThat(second.ended).as("the other device stays connected").isFalse();

        Long coachUser = jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
        var s = patch("/api/admin/users/" + coachUser + "/suspend", fixtures.adminToken(), "{\"reason\":\"it\"}");
        assertThat(s.status()).as(s.body()).isEqualTo(200);
        awaitEnded(second);
    }

    private static void awaitEnded(Listener l) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!l.ended && System.nanoTime() < deadline) Thread.sleep(50);
        assertThat(l.ended).as("stream closed by the server").isTrue();
    }
}
