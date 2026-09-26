package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Feature 6 (phase_bv) — coach ↔ client messaging about one package purchase.
 *
 * <p>Everything goes through HTTP with real session tokens, because the claims
 * under test are about who the server decides the caller is: the sender is the
 * session, never a body field; a stranger's conversation or package is a 404;
 * each message notifies the other person — and only them — pointing at the
 * right conversation.
 */
class PackageMessagingIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("1000.00");
    private static final ObjectMapper JSON = new ObjectMapper();

    private Long client;
    private Long coach;
    private String clientToken;
    private String coachToken;
    private Long clientPackage;

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.fitlink.messaging.service.MessageRateLimiter rateLimiter;

    @BeforeEach
    void aPackageBetweenThem() {
        rateLimiter.clear();
        client = fixtures.client();
        coach = fixtures.coach();
        clientToken = fixtures.tokenForClient(client);
        coachToken = fixtures.tokenForCoach(coach);
        clientPackage = buy(client, fixtures.coachPackage(coach, PRICE));
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private Long buy(Long buyer, Long coachPackage) {
        var reply = post("/api/client-packages/purchase", fixtures.tokenForClient(buyer), null,
                "{\"clientProfileId\":" + buyer + ",\"coachPackageId\":" + coachPackage
                        + ",\"paymentMethod\":\"VISA\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return json(reply).get("id").asLong();
    }

    private static JsonNode json(HttpReply reply) {
        try {
            return JSON.readTree(reply.body());
        } catch (Exception e) {
            throw new AssertionError("not JSON: " + reply.body(), e);
        }
    }

    private HttpReply open(Long pkg, String token) {
        return post("/api/client-packages/" + pkg + "/conversation", token, null, "{}");
    }

    private Long opened(Long pkg, String token) {
        var reply = open(pkg, token);
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        return json(reply).get("id").asLong();
    }

    private HttpReply send(Long conversation, String token, String text) {
        try {
            return post("/api/conversations/" + conversation + "/messages", token, null,
                    JSON.writeValueAsString(java.util.Map.of("content", text)));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private Long sent(Long conversation, String token, String text) {
        var reply = send(conversation, token, text);
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return json(reply).get("id").asLong();
    }

    private Long userOfClient(Long c) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, c);
    }

    private Long userOfCoach(Long c) {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, c);
    }

    /** Message notifications addressed to this user about this conversation. */
    private int messageNotifications(Long userId, Long conversation) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id = ? "
                + "AND message_key = 'message.received' AND ref_type = 'CONVERSATION' AND ref_id = ?",
                Integer.class, userId, conversation);
    }

    private int allMessageNotifications(Long userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id = ? "
                + "AND message_key = 'message.received'", Integer.class, userId);
    }

    private JsonNode conversation(Long id, String token) {
        var reply = httpGet("/api/conversations/" + id, token);
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        return json(reply);
    }

    // ── the two directions ────────────────────────────────────────────────

    @Nested
    @DisplayName("Message → notification")
    class Notifications {

        @Test
        @DisplayName("A: client → coach — stored, coach notified with the conversation, client not")
        void clientToCoach() {
            Long conv = opened(clientPackage, clientToken);
            Long msg = sent(conv, clientToken, "Hello Coach, I have a question about my package.");

            assertThat(jdbc.queryForObject("SELECT content FROM package_messages WHERE id = ?", String.class, msg))
                    .isEqualTo("Hello Coach, I have a question about my package.");
            assertThat(jdbc.queryForObject("SELECT sender_role FROM package_messages WHERE id = ?", String.class, msg))
                    .isEqualTo("CLIENT");
            assertThat(messageNotifications(userOfCoach(coach), conv)).isEqualTo(1);
            assertThat(allMessageNotifications(userOfClient(client))).as("no echo to the sender").isZero();

            // The notification the coach's app reads points at the conversation.
            var inbox = httpGet("/api/users/" + userOfCoach(coach) + "/notifications", coachToken);
            JsonNode n = json(inbox).get(0);
            assertThat(n.get("messageKey").asText()).isEqualTo("message.received");
            assertThat(n.get("refType").asText()).isEqualTo("CONVERSATION");
            assertThat(n.get("refId").asLong()).isEqualTo(conv);
            assertThat(n.get("params").get("preview").asText()).startsWith("Hello Coach");
        }

        @Test
        @DisplayName("B: coach → client — stored, client notified, coach not")
        void coachToClient() {
            Long conv = opened(clientPackage, coachToken);
            sent(conv, coachToken, "See you tomorrow at 6.");
            assertThat(messageNotifications(userOfClient(client), conv)).isEqualTo(1);
            assertThat(allMessageNotifications(userOfCoach(coach))).isZero();

            var mine = json(httpGet("/api/conversations/" + conv + "/messages", coachToken)).get(0);
            assertThat(mine.get("mine").asBoolean()).isTrue();
            assertThat(mine.get("senderRole").asText()).isEqualTo("COACH");
            var theirs = json(httpGet("/api/conversations/" + conv + "/messages", clientToken)).get(0);
            assertThat(theirs.get("mine").asBoolean()).isFalse();
        }

        @Test
        @DisplayName("C: two packages between the same two people are two conversations, each notification its own")
        void multiplePackages() {
            // One live package per client and coach at a time (existing rule),
            // so the second is bought once the first has ended.
            Long a = opened(clientPackage, clientToken);
            assertThat(opened(clientPackage, coachToken)).as("the coach reaches the same one").isEqualTo(a);
            sent(a, clientToken, "About package A");
            jdbc.update("UPDATE client_packages SET expires_at = now() - interval '1 minute' WHERE id = ?",
                    clientPackage);
            Long second = buy(client, fixtures.coachPackage(coach, PRICE));
            Long b = opened(second, clientToken);
            assertThat(a).isNotEqualTo(b);
            sent(b, clientToken, "About package B");
            assertThat(messageNotifications(userOfCoach(coach), a)).isEqualTo(1);
            assertThat(messageNotifications(userOfCoach(coach), b)).isEqualTo(1);
            assertThat(json(httpGet("/api/conversations/" + a + "/messages", coachToken))).hasSize(1);
            assertThat(json(httpGet("/api/conversations/" + a + "/messages", coachToken)).get(0)
                    .get("content").asText()).isEqualTo("About package A");
            assertThat(conversation(b, coachToken).get("clientPackageId").asLong()).isEqualTo(second);
        }
    }

    // ── who may ───────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Authorisation")
    class Authorisation {

        @Test
        @DisplayName("Sender is the session: senderId / clientId / coachId / packageId in the body are ignored")
        void spoofedBodyIgnored() {
            Long conv = opened(clientPackage, clientToken);
            Long stranger = fixtures.client();
            var reply = post("/api/conversations/" + conv + "/messages", clientToken, null,
                    "{\"content\":\"hi\",\"senderId\":" + userOfClient(stranger) + ",\"senderRole\":\"COACH\","
                            + "\"clientId\":" + stranger + ",\"coachId\":999,\"packageId\":999,\"recipientId\":"
                            + userOfClient(stranger) + "}");
            assertThat(reply.status()).as(reply.body()).isEqualTo(201);
            Long msg = json(reply).get("id").asLong();
            assertThat(jdbc.queryForObject("SELECT sender_user_id FROM package_messages WHERE id = ?", Long.class, msg))
                    .isEqualTo(userOfClient(client));
            assertThat(jdbc.queryForObject("SELECT sender_role FROM package_messages WHERE id = ?", String.class, msg))
                    .isEqualTo("CLIENT");
            assertThat(allMessageNotifications(userOfClient(stranger))).isZero();
            assertThat(messageNotifications(userOfCoach(coach), conv)).isEqualTo(1);
        }

        @Test
        @DisplayName("Another client: every conversation route and the package's open are 404")
        void otherClient() {
            Long conv = opened(clientPackage, clientToken);
            sent(conv, clientToken, "private");
            String other = fixtures.tokenForClient(fixtures.client());

            assertThat(open(clientPackage, other).status()).as("packageId manipulation").isEqualTo(404);
            assertThat(httpGet("/api/conversations/" + conv, other).status()).isEqualTo(404);
            assertThat(httpGet("/api/conversations/" + conv + "/messages", other).status()).isEqualTo(404);
            assertThat(send(conv, other, "intrude").status()).isEqualTo(404);
            assertThat(patch("/api/conversations/" + conv + "/read", other, null).status()).isEqualTo(404);
            assertThat(json(httpGet("/api/conversations", other))).isEmpty();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM package_messages", Integer.class)).isEqualTo(1);
        }

        @Test
        @DisplayName("Another coach, and the coach's own gym, cannot reach the conversation")
        void otherCoachAndGym() {
            Long gym = fixtures.gym();
            fixtures.affiliate(coach, gym);
            Long conv = opened(clientPackage, clientToken);
            String otherCoach = fixtures.tokenForCoach(fixtures.coach());
            String gymToken = fixtures.tokenForGymManager(gym);

            // A coach is refused by the service (404); a gym manager already by
            // the role rule (403) — neither says whether the ids exist.
            for (String token : List.of(otherCoach, gymToken)) {
                assertThat(open(clientPackage, token).status()).isIn(403, 404);
                assertThat(httpGet("/api/conversations/" + conv, token).status()).isIn(403, 404);
                assertThat(httpGet("/api/conversations/" + conv + "/messages", token).status()).isIn(403, 404);
                assertThat(send(conv, token, "intrude").status()).isIn(403, 404);
            }
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM package_messages", Integer.class)).isZero();
        }

        @Test
        @DisplayName("No session is 401; an admin is not a participant either")
        void anonymousAndAdmin() {
            Long conv = opened(clientPackage, clientToken);
            assertThat(httpGet("/api/conversations/" + conv, null).status()).isEqualTo(401);
            assertThat(post("/api/conversations/" + conv + "/messages", null, null, "{\"content\":\"x\"}").status())
                    .isEqualTo(401);
            String admin = fixtures.adminToken();
            assertThat(httpGet("/api/conversations/" + conv + "/messages", admin).status()).isEqualTo(404);
            assertThat(send(conv, admin, "x").status()).isEqualTo(404);
        }

        @Test
        @DisplayName("Opening is idempotent and race-safe: one conversation per package and coach")
        void openRace() {
            var attempts = race(8, () -> open(clientPackage, clientToken));
            assertThat(attempts).allMatch(a -> a.succeeded() && a.value().status() == 200);
            assertThat(attempts.stream().map(a -> json(a.value()).get("id").asLong()).distinct()).hasSize(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM package_conversations", Integer.class)).isEqualTo(1);
        }
    }

    // ── content ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("Empty, blank and oversized messages are 400; 2000 characters is fine; text is stored as sent")
    void validation() {
        Long conv = opened(clientPackage, clientToken);
        assertThat(send(conv, clientToken, "").status()).isEqualTo(400);
        assertThat(send(conv, clientToken, "   \n\t ").status()).isEqualTo(400);
        assertThat(send(conv, clientToken, "x".repeat(2001)).status()).isEqualTo(400);
        assertThat(post("/api/conversations/" + conv + "/messages", clientToken, null, "{}").status()).isEqualTo(400);
        assertThat(post("/api/conversations/" + conv + "/messages", clientToken, null, "not json").status())
                .isEqualTo(400);
        assertThat(send(conv, clientToken, "\u0000\u202E").status()).as("nothing left once stripped").isEqualTo(400);
        Long stripped = sent(conv, clientToken, "bad\u0000by\u202Ete");
        assertThat(jdbc.queryForObject("SELECT content FROM package_messages WHERE id = ?", String.class, stripped))
                .as("NUL and bidi overrides removed").isEqualTo("badbyte");
        assertThat(send(conv, clientToken, "y".repeat(2000)).status()).isEqualTo(201);
        Long html = sent(conv, clientToken, "  <script>alert(1)</script>  ");
        assertThat(jdbc.queryForObject("SELECT content FROM package_messages WHERE id = ?", String.class, html))
                .as("trimmed, otherwise verbatim — rendering is the app's job, as text")
                .isEqualTo("<script>alert(1)</script>");
        assertThat(allMessageNotifications(userOfCoach(coach))).as("only the three accepted").isEqualTo(3);
    }

    @Test
    @DisplayName("Sending is rate limited per sender (429), and the other side is unaffected")
    void rateLimited() {
        Long conv = opened(clientPackage, clientToken);
        for (int i = 0; i < 20; i++) sent(conv, clientToken, "m" + i);
        var over = send(conv, clientToken, "one too many");
        assertThat(over.status()).isEqualTo(429);
        assertThat(allMessageNotifications(userOfCoach(coach))).isEqualTo(20);
        assertThat(send(conv, coachToken, "I can still reply").status()).isEqualTo(201);
    }

    // ── read state and paging ─────────────────────────────────────────────

    @Test
    @DisplayName("Unread counts the other side's messages; marking read clears it and its notifications only")
    void readState() {
        Long conv = opened(clientPackage, clientToken);
        sent(conv, coachToken, "one");
        sent(conv, coachToken, "two");
        // An unrelated notification the conversation must not touch.
        Long unrelated = jdbc.queryForObject("INSERT INTO notifications (user_id, title, body, is_read) "
                + "VALUES (?, 't', 'b', false) RETURNING id", Long.class, userOfClient(client));

        JsonNode row = json(httpGet("/api/conversations", clientToken)).get(0);
        assertThat(row.get("unreadCount").asLong()).isEqualTo(2);
        assertThat(row.get("lastMessagePreview").asText()).isEqualTo("two");
        assertThat(row.get("lastMessageMine").asBoolean()).isFalse();
        assertThat(conversation(conv, coachToken).get("unreadCount").asLong()).as("own messages are not unread")
                .isZero();

        assertThat(patch("/api/conversations/" + conv + "/read", clientToken, null).status()).isEqualTo(204);
        assertThat(conversation(conv, clientToken).get("unreadCount").asLong()).isZero();
        assertThat(jdbc.queryForObject("SELECT is_read FROM notifications WHERE id = ?", Boolean.class, unrelated))
                .as("the unrelated one stays unread").isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE ref_type = 'CONVERSATION' "
                + "AND ref_id = ? AND user_id = ? AND is_read = false", Integer.class, conv, userOfClient(client)))
                .as("the conversation's own are read").isZero();

        sent(conv, coachToken, "three");
        assertThat(conversation(conv, clientToken).get("unreadCount").asLong()).isEqualTo(1);
        // Replying reads everything before it.
        sent(conv, clientToken, "thanks");
        assertThat(conversation(conv, clientToken).get("unreadCount").asLong()).isZero();
        assertThat(conversation(conv, coachToken).get("unreadCount").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("History pages newest first by id cursor, bounded")
    void paging() {
        Long conv = opened(clientPackage, clientToken);
        List<Long> ids = new ArrayList<>();
        for (int i = 1; i <= 5; i++) ids.add(sent(conv, i % 2 == 0 ? coachToken : clientToken, "m" + i));

        JsonNode first = json(httpGet("/api/conversations/" + conv + "/messages?size=2", clientToken));
        assertThat(first).hasSize(2);
        assertThat(first.get(0).get("id").asLong()).isEqualTo(ids.get(4));
        assertThat(first.get(1).get("id").asLong()).isEqualTo(ids.get(3));
        JsonNode next = json(httpGet("/api/conversations/" + conv + "/messages?size=2&before=" + ids.get(3),
                clientToken));
        assertThat(next.get(0).get("id").asLong()).isEqualTo(ids.get(2));
        assertThat(httpGet("/api/conversations/" + conv + "/messages?size=101", clientToken).status())
                .isEqualTo(400);
        assertThat(httpGet("/api/conversations/" + conv + "/messages?size=0", clientToken).status())
                .isEqualTo(400);
    }

    // ── the package's lifecycle ───────────────────────────────────────────

    @Nested
    @DisplayName("Package lifecycle")
    class Lifecycle {

        @Test
        @DisplayName("Expired: history readable, sending refused, and no new conversation on an expired package")
        void expired() {
            Long conv = opened(clientPackage, clientToken);
            sent(conv, clientToken, "before it ended");
            jdbc.update("UPDATE client_packages SET expires_at = now() - interval '1 minute' WHERE id = ?",
                    clientPackage);

            JsonNode c = conversation(conv, clientToken);
            assertThat(c.get("canSend").asBoolean()).isFalse();
            assertThat(c.get("closedReason").asText()).isEqualTo("ENDED");
            assertThat(send(conv, clientToken, "after").status()).isEqualTo(409);
            assertThat(send(conv, coachToken, "after").status()).isEqualTo(409);
            assertThat(json(httpGet("/api/conversations/" + conv + "/messages", coachToken))).hasSize(1);
            assertThat(opened(clientPackage, clientToken)).as("re-opening returns the history").isEqualTo(conv);

            Long fresh = buy(client, fixtures.coachPackage(coach, PRICE));
            jdbc.update("UPDATE client_packages SET expires_at = now() - interval '1 minute' WHERE id = ?", fresh);
            assertThat(open(fresh, clientToken).status()).isEqualTo(409);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM package_conversations WHERE client_package_id = ?",
                    Integer.class, fresh)).isZero();
        }

        @Test
        @DisplayName("Refunded in full by admin: the package ends, so the conversation closes")
        void refunded() {
            Long conv = opened(clientPackage, clientToken);
            Long payment = jdbc.queryForObject("SELECT id FROM payments WHERE client_package_id = ?", Long.class,
                    clientPackage);
            var refund = post("/api/admin/payouts/payments/" + payment + "/send-to-client", fixtures.adminToken(),
                    null, "{\"amount\":1000,\"reason\":\"Refund\"}");
            assertThat(refund.status()).as(refund.body()).isEqualTo(200);

            JsonNode c = conversation(conv, clientToken);
            assertThat(c.get("canSend").asBoolean()).isFalse();
            assertThat(c.get("closedReason").asText()).isEqualTo("ENDED");
            assertThat(send(conv, clientToken, "hello?").status()).isEqualTo(409);
        }

        @Test
        @DisplayName("Every session used: closed as USED_UP")
        void usedUp() {
            Long conv = opened(clientPackage, clientToken);
            jdbc.update("UPDATE client_packages SET sessions_remaining = 0 WHERE id = ?", clientPackage);
            assertThat(conversation(conv, coachToken).get("closedReason").asText()).isEqualTo("USED_UP");
            assertThat(send(conv, coachToken, "x").status()).isEqualTo(409);
        }

        @Test
        @DisplayName("Unconfirmed (historical cash) or awaiting a gym-assigned coach: nothing opens")
        void notYetLive() {
            jdbc.update("UPDATE client_packages SET payment_confirmation_status = 'PENDING' WHERE id = ?",
                    clientPackage);
            assertThat(open(clientPackage, clientToken).status()).isEqualTo(409);
            jdbc.update("UPDATE client_packages SET payment_confirmation_status = 'CONFIRMED', "
                    + "coach_assignment_pending = true WHERE id = ?", clientPackage);
            assertThat(open(clientPackage, clientToken).status()).isEqualTo(409);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM package_conversations", Integer.class)).isZero();
        }

        @Test
        @DisplayName("Coach reassigned: old thread read-only for the old coach, invisible to the new one, who gets a fresh one")
        void coachReassigned() {
            Long conv = opened(clientPackage, clientToken);
            sent(conv, clientToken, "to the first coach");
            Long newCoach = fixtures.coach();
            String newCoachToken = fixtures.tokenForCoach(newCoach);
            jdbc.update("UPDATE client_packages SET coach_profile_id = ? WHERE id = ?", newCoach, clientPackage);

            JsonNode old = conversation(conv, coachToken);
            assertThat(old.get("closedReason").asText()).isEqualTo("COACH_CHANGED");
            assertThat(send(conv, coachToken, "still here").status()).isEqualTo(409);
            assertThat(httpGet("/api/conversations/" + conv + "/messages", newCoachToken).status()).isEqualTo(404);

            Long fresh = opened(clientPackage, clientToken);
            assertThat(fresh).isNotEqualTo(conv);
            assertThat(opened(clientPackage, newCoachToken)).isEqualTo(fresh);
            sent(fresh, clientToken, "hello new coach");
            assertThat(messageNotifications(userOfCoach(newCoach), fresh)).isEqualTo(1);
            assertThat(messageNotifications(userOfCoach(coach), fresh)).isZero();
        }

        @Test
        @DisplayName("Suspended coach: the client can read the history but not send")
        void suspendedCoach() {
            Long conv = opened(clientPackage, clientToken);
            sent(conv, coachToken, "hello");
            var s = patch("/api/admin/users/" + userOfCoach(coach) + "/suspend", fixtures.adminToken(),
                    "{\"reason\":\"it\"}");
            assertThat(s.status()).as(s.body()).isEqualTo(200);

            assertThat(conversation(conv, clientToken).get("closedReason").asText()).isEqualTo("COACH_UNAVAILABLE");
            var refused = send(conv, clientToken, "are you there?");
            assertThat(refused.status()).isEqualTo(404);
            assertThat(refused.body()).contains("COACH_UNAVAILABLE");
            assertThat(json(httpGet("/api/conversations/" + conv + "/messages", clientToken))).hasSize(1);
        }
    }
}
