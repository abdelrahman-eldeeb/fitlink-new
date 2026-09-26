package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.provider.payment.MockPaymentProvider;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * FitLink Tokens (phase_bu, owner brief 2026-09-25), over HTTP against a real
 * database: the wallet, buying Tokens by card, paying with them for all four
 * things FitLink sells, refunds, and every way a client might try to get Tokens
 * or goods they did not pay for.
 *
 * <p>Owner rules under test: a product's Token cost is its EGP price rounded
 * UP to whole Tokens; a Token's value is locked when it is bought; refunds of
 * Token purchases come back as Tokens, card refunds to EGP My Credit; payment
 * method never changes what the client gets; cash is refused.
 */
class TokenCurrencyIT extends IntegrationTestBase {

    @Autowired private MockPaymentProvider provider;

    private static final String SESSION_BODY =
            "{\"clientProfileId\":%d,\"availabilitySlotId\":%d,\"sessionType\":\"IN_PERSON\",\"paymentMethod\":\"%s\"}";

    // ── helpers ──────────────────────────────────────────────────────────────

    private int balance(Long client) {
        return fixtures.tokenBalance(client);
    }

    private HttpReply bookSession(Long client, Long slot, String method) {
        return post("/api/bookings", fixtures.tokenForClient(client), null,
                SESSION_BODY.formatted(client, slot, method));
    }

    private Long newPackage(String admin, int tokens, String price) {
        var reply = post("/api/admin/tokens/packages", admin, null,
                "{\"tokens\":" + tokens + ",\"priceEgp\":" + price + "}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT max(id) FROM token_packages WHERE tokens = ?", Long.class, tokens);
    }

    private Long startPurchase(Long client, Long tokenPackageId) {
        var reply = post("/api/clients/" + client + "/tokens/purchases", fixtures.tokenForClient(client), null,
                "{\"tokenPackageId\":" + tokenPackageId + "}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        assertThat(reply.body()).contains("\"status\":\"PENDING\"");
        return number(reply.body(), "\"purchase\":\\{\"id\":(\\d+)");
    }

    private HttpReply confirm(Long client, Long purchaseId) {
        return post("/api/clients/" + client + "/tokens/purchases/" + purchaseId + "/confirm",
                fixtures.tokenForClient(client), null, "{}");
    }

    private static Long number(String json, String regex) {
        Matcher m = Pattern.compile(regex).matcher(json);
        assertThat(m.find()).as(json).isTrue();
        return Long.parseLong(m.group(1));
    }

    private long ledgerRows(Long client, String type) {
        return jdbc.queryForObject("SELECT count(*) FROM token_transactions WHERE client_profile_id = ? AND type = ?",
                Long.class, client, type);
    }

    private HttpReply signedWebhook(String payload) {
        return rawWebhook(payload, provider.sign(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private HttpReply rawWebhook(String payload, String signature) {
        try {
            var builder = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + "/api/payments/webhook"))
                    .header("Content-Type", "application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(payload));
            if (signature != null) builder.header(MockPaymentProvider.SIGNATURE_HEADER, signature);
            var r = HTTP.send(builder.build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static final java.net.http.HttpClient HTTP = java.net.http.HttpClient.newHttpClient();

    private static String webhookBody(String eventId, Long purchaseId, String amount) {
        return "{\"eventId\":\"" + eventId + "\",\"reference\":\"TOK-" + purchaseId + "\",\"paid\":true,"
                + "\"amount\":\"" + amount + "\",\"currency\":\"EGP\"}";
    }

    // ── the wallet ───────────────────────────────────────────────────────────

    @Nested
    @DisplayName("the wallet")
    class Wallet {

        @Test
        @DisplayName("a new client has an empty wallet, read from the server, with today's Token value")
        void emptyWallet() {
            Long client = fixtures.client();
            var reply = httpGet("/api/clients/" + client + "/tokens", fixtures.tokenForClient(client));
            assertThat(reply.status()).as(reply.body()).isEqualTo(200);
            assertThat(reply.body()).contains("\"balance\":0").contains("\"tokenValueEgp\":100");
        }

        @Test
        @DisplayName("nobody else reads it: not another client, not a coach who served the client, not anonymous")
        void privateToTheClient() {
            Long client = fixtures.client();
            fixtures.tokens(client, 5);
            Long coach = fixtures.coach();
            // A completed session makes this coach one of the client's providers,
            // who may read most of the client's data — but not the wallet.
            var booked = bookSession(client, fixtures.slot(coach, 1), "VISA");
            Long bookingId = number(booked.body(), "\"id\":(\\d+)");
            jdbc.update("UPDATE bookings SET status = 'COMPLETED' WHERE id = ?", bookingId);

            assertThat(httpGet("/api/clients/" + client + "/tokens", fixtures.tokenForClient(fixtures.client())).status())
                    .isIn(403, 404);
            assertThat(httpGet("/api/clients/" + client + "/tokens", fixtures.tokenForCoach(coach)).status())
                    .isEqualTo(403);
            assertThat(httpGet("/api/clients/" + client + "/tokens/transactions", fixtures.tokenForCoach(coach)).status())
                    .isEqualTo(403);
            assertThat(httpGet("/api/clients/" + client + "/tokens", null).status()).isEqualTo(401);
        }

        @Test
        @DisplayName("the ledger records every movement with the balance before and after")
        void historyShowsBalances() {
            Long client = fixtures.client();
            fixtures.tokens(client, 12);
            assertThat(bookSession(client, fixtures.slot(fixtures.coach(), 1), "TOKENS").status()).isEqualTo(201);

            var history = httpGet("/api/clients/" + client + "/tokens/transactions", fixtures.tokenForClient(client));
            assertThat(history.status()).isEqualTo(200);
            assertThat(history.body())
                    .contains("\"type\":\"PAYMENT\",\"amount\":-5,\"balanceBefore\":12,\"balanceAfter\":7")
                    .contains("\"type\":\"ADMIN_CREDIT\",\"amount\":12,\"balanceBefore\":0,\"balanceAfter\":12")
                    .contains("\"referenceType\":\"BOOKING\"");
            assertThat(history.body()).as("the client is not told which admin").doesNotContain("\"createdByName\":\"");
        }
    }

    // ── buying Tokens ────────────────────────────────────────────────────────

    @Nested
    @DisplayName("buying Tokens by card")
    class Buying {

        @Test
        @DisplayName("the store's prices come from the server; a purchase credits only after the server confirms the charge, once")
        void purchaseCreditsOnceAfterConfirmation() {
            String admin = fixtures.adminToken();
            Long pack = newPackage(admin, 50, "5000.00");
            Long client = fixtures.client();

            var store = httpGet("/api/tokens/store", fixtures.tokenForClient(client));
            assertThat(store.body()).contains("\"tokens\":50,\"priceEgp\":5000.00");

            Long purchase = startPurchase(client, pack);
            assertThat(balance(client)).as("nothing before the charge is confirmed").isZero();

            var first = confirm(client, purchase);
            assertThat(first.status()).as(first.body()).isEqualTo(200);
            assertThat(first.body()).contains("\"status\":\"PAID\"");
            assertThat(balance(client)).isEqualTo(50);

            var again = confirm(client, purchase);
            assertThat(again.status()).isEqualTo(200);
            assertThat(balance(client)).as("confirming again credits nothing").isEqualTo(50);
            assertThat(ledgerRows(client, "PURCHASE")).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_transactions WHERE type = 'TOKEN_PURCHASE' "
                    + "AND token_purchase_id = ? AND amount = 5000.00", Long.class, purchase)).isEqualTo(1);
        }

        @Test
        @DisplayName("a client cannot choose the Tokens or the price: extra fields are ignored, the package decides")
        void quantityAndPriceCannotBeManipulated() {
            String admin = fixtures.adminToken();
            Long pack = newPackage(admin, 10, "1000.00");
            Long client = fixtures.client();

            var reply = post("/api/clients/" + client + "/tokens/purchases", fixtures.tokenForClient(client), null,
                    "{\"tokenPackageId\":" + pack + ",\"tokens\":100000,\"priceEgp\":1,\"unitValueEgp\":0.01}");
            assertThat(reply.status()).as(reply.body()).isEqualTo(201);
            Long purchase = number(reply.body(), "\"purchase\":\\{\"id\":(\\d+)");
            confirm(client, purchase);
            assertThat(balance(client)).isEqualTo(10);
            assertThat(jdbc.queryForObject("SELECT price_egp FROM token_purchases WHERE id = ?", BigDecimal.class, purchase))
                    .isEqualByComparingTo("1000.00");
        }

        @Test
        @DisplayName("an inactive package cannot be bought; another client's purchase cannot be confirmed")
        void inactiveAndForeign() {
            String admin = fixtures.adminToken();
            Long pack = newPackage(admin, 10, "1000.00");
            Long client = fixtures.client();
            Long purchase = startPurchase(client, pack);

            Long other = fixtures.client();
            assertThat(confirm(other, purchase).status()).as("not theirs").isEqualTo(404);
            assertThat(post("/api/clients/" + client + "/tokens/purchases/" + purchase + "/confirm",
                    fixtures.tokenForClient(other), null, "{}").status()).as("not their path").isIn(403, 404);
            assertThat(balance(client)).isZero();

            assertThat(post("/api/admin/tokens/packages/" + pack, admin, null, "{}").status()).isIn(404, 405);
            var off = put("/api/admin/tokens/packages/" + pack, admin, "{\"active\":false}");
            assertThat(off.status()).as(off.body()).isEqualTo(200);
            var refused = post("/api/clients/" + client + "/tokens/purchases", fixtures.tokenForClient(client), null,
                    "{\"tokenPackageId\":" + pack + "}");
            assertThat(refused.status()).isEqualTo(409);
        }

        @Test
        @DisplayName("a signed webhook credits once; a replay and a second event for the same purchase credit nothing")
        void webhookCreditsOnce() {
            String admin = fixtures.adminToken();
            Long pack = newPackage(admin, 25, "2500.00");
            Long client = fixtures.client();
            Long purchase = startPurchase(client, pack);

            String payload = webhookBody("evt-tok-1", purchase, "2500.00");
            var first = signedWebhook(payload);
            assertThat(first.status()).as(first.body()).isEqualTo(200);
            assertThat(first.body()).contains("PROCESSED");
            assertThat(balance(client)).isEqualTo(25);

            assertThat(signedWebhook(payload).body()).as("the same event again").contains("DUPLICATE");
            assertThat(signedWebhook(webhookBody("evt-tok-2", purchase, "2500.00")).status()).isEqualTo(200);
            assertThat(confirm(client, purchase).body()).contains("\"status\":\"PAID\"");
            assertThat(balance(client)).as("still once").isEqualTo(25);
            assertThat(ledgerRows(client, "PURCHASE")).isEqualTo(1);
        }

        @Test
        @DisplayName("a webhook for the wrong amount, or unsigned, credits nothing")
        void badWebhooksCreditNothing() {
            String admin = fixtures.adminToken();
            Long pack = newPackage(admin, 10, "1000.00");
            Long client = fixtures.client();
            Long purchase = startPurchase(client, pack);

            assertThat(signedWebhook(webhookBody("evt-tok-cheap", purchase, "1.00")).body()).contains("REJECTED_AMOUNT");
            assertThat(rawWebhook(webhookBody("evt-tok-unsigned", purchase, "1000.00"), null).status()).isEqualTo(400);
            assertThat(rawWebhook(webhookBody("evt-tok-forged", purchase, "1000.00"), "00ff").status()).isEqualTo(400);
            assertThat(balance(client)).isZero();
            assertThat(jdbc.queryForObject("SELECT status FROM token_purchases WHERE id = ?", String.class, purchase))
                    .isEqualTo("PENDING");
        }

        @Test
        @DisplayName("race: eight confirms of one purchase credit it exactly once")
        void concurrentConfirmsCreditOnce() {
            String admin = fixtures.adminToken();
            Long pack = newPackage(admin, 10, "1000.00");
            Long client = fixtures.client();
            Long purchase = startPurchase(client, pack);

            race(8, () -> confirm(client, purchase));

            assertThat(balance(client)).isEqualTo(10);
            assertThat(ledgerRows(client, "PURCHASE")).isEqualTo(1);
        }
    }

    // ── paying with Tokens ───────────────────────────────────────────────────

    @Nested
    @DisplayName("paying with Tokens")
    class Paying {

        @Test
        @DisplayName("a session: the same booking and held payment as a card one, and the Tokens taken")
        void session() {
            Long client = fixtures.client();
            fixtures.tokens(client, 20);
            Long coach = fixtures.coach();

            var reply = bookSession(client, fixtures.slot(coach, 1), "TOKENS");
            assertThat(reply.status()).as(reply.body()).isEqualTo(201);
            Long booking = number(reply.body(), "\"id\":(\\d+)");

            assertThat(balance(client)).as("500 EGP at 100 a Token").isEqualTo(15);
            assertThat(jdbc.queryForObject("SELECT status || '/' || settlement_status || '/' || amount FROM payments "
                    + "WHERE booking_id = ?", String.class, booking)).isEqualTo("COMPLETED/HELD/500.00");
            assertThat(jdbc.queryForObject("SELECT payment_method FROM financial_transactions WHERE booking_id = ? "
                    + "AND type = 'CLIENT_PAYMENT'", String.class, booking)).isEqualTo("TOKENS");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM qr_credentials WHERE booking_id = ?", Long.class, booking))
                    .as("a QR like any other booking").isEqualTo(1);
            assertThat(fixtures.clientBalance(client)).as("EGP My Credit untouched").isEqualByComparingTo("0");
        }

        @Test
        @DisplayName("not enough Tokens: 409 INSUFFICIENT_TOKENS with required / available / missing, and nothing booked or taken")
        void insufficient() {
            Long client = fixtures.client();
            fixtures.tokens(client, 3);
            Long slot = fixtures.slot(fixtures.coach(), 1);

            var reply = bookSession(client, slot, "TOKENS");
            assertThat(reply.status()).isEqualTo(409);
            assertThat(reply.body()).contains("\"error\":\"INSUFFICIENT_TOKENS\"")
                    .contains("\"required\":5").contains("\"available\":3").contains("\"missing\":2");
            assertThat(balance(client)).isEqualTo(3);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM bookings WHERE client_profile_id = ?", Long.class, client))
                    .isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM payments WHERE client_profile_id = ?", Long.class, client))
                    .isZero();
            assertThat(jdbc.queryForObject("SELECT is_booked FROM availability_slots WHERE id = ?", Boolean.class, slot))
                    .as("the slot was given back").isFalse();
        }

        @Test
        @DisplayName("the quote the checkout shows comes from the server")
        void quote() {
            Long client = fixtures.client();
            fixtures.tokens(client, 3);
            var q = httpGet("/api/clients/" + client + "/tokens/quote?amountEgp=250", fixtures.tokenForClient(client));
            assertThat(q.body()).contains("\"required\":3").contains("\"available\":3").contains("\"affordable\":true");
            q = httpGet("/api/clients/" + client + "/tokens/quote?amountEgp=450", fixtures.tokenForClient(client));
            assertThat(q.body()).contains("\"required\":5").contains("\"missing\":2").contains("\"affordable\":false");
        }

        @Test
        @DisplayName("a class place, rounded up: 100 EGP is 1 Token")
        void classPlace() {
            Long client = fixtures.client();
            fixtures.tokens(client, 4);
            Long cls = fixtures.classSchedule(fixtures.gym(), 5);
            var reply = post("/api/classes/" + cls + "/registrations", fixtures.tokenForClient(client), null,
                    "{\"clientProfileId\":" + client + ",\"paymentMethod\":\"TOKENS\"}");
            assertThat(reply.status()).as(reply.body()).isIn(200, 201);
            assertThat(balance(client)).isEqualTo(3);
            assertThat(jdbc.queryForObject("SELECT payment_method FROM class_registrations WHERE client_profile_id = ?",
                    String.class, client)).isEqualTo("TOKENS");
        }

        @Test
        @DisplayName("a package: exactly the entitlement a card buyer gets — same package, sessions, expiry and split")
        void packageEntitlementIsIdentical() {
            Long coach = fixtures.coach();
            Long gym = fixtures.gym();
            fixtures.affiliate(coach, gym);
            Long pkg = fixtures.coachPackage(coach, new BigDecimal("900.00"));
            jdbc.update("UPDATE coach_packages SET package_type = 'SESSION_COUNT', session_count = 10, "
                    + "duration_days = NULL WHERE id = ?", pkg);

            Long card = fixtures.client();
            Long tokens = fixtures.client();
            fixtures.tokens(tokens, 9);
            for (var buyer : List.of(Map.entry(card, "VISA"), Map.entry(tokens, "TOKENS"))) {
                var reply = post("/api/client-packages/purchase", fixtures.tokenForClient(buyer.getKey()), null,
                        "{\"clientProfileId\":" + buyer.getKey() + ",\"coachPackageId\":" + pkg
                                + ",\"paymentMethod\":\"" + buyer.getValue() + "\"}");
                assertThat(reply.status()).as(reply.body()).isEqualTo(201);
            }
            String entitlement = "SELECT cp.coach_package_id || '/' || cp.sessions_remaining || '/' "
                    + "|| coalesce(cp.expires_at::text, 'none') || '/' || cp.payment_confirmation_status || '/' "
                    + "|| p.amount || '/' || p.coach_payout_amount || '/' || p.gym_payout_amount || '/' || p.settlement_status "
                    + "FROM client_packages cp JOIN payments p ON p.client_package_id = cp.id WHERE cp.client_profile_id = ?";
            assertThat(jdbc.queryForObject(entitlement, String.class, tokens))
                    .isEqualTo(jdbc.queryForObject(entitlement, String.class, card))
                    .startsWith(pkg + "/10/none/CONFIRMED/900.00/");
            assertThat(balance(tokens)).isZero();
            assertThat(jdbc.queryForObject("SELECT payment_method FROM client_packages WHERE client_profile_id = ?",
                    String.class, tokens)).isEqualTo("TOKENS");
        }

        @Test
        @DisplayName("a membership: exactly the entitlement a card buyer gets — same tier, dates and held fee")
        void membershipEntitlementIsIdentical() {
            Long gym = fixtures.gym();
            Long tier = fixtures.membershipTier(gym, new BigDecimal("1000.00"));
            Long card = fixtures.client();
            Long tokens = fixtures.client();
            fixtures.tokens(tokens, 13);
            BigDecimal escrow = fixtures.platformBalance();
            for (var buyer : List.of(Map.entry(card, "VISA"), Map.entry(tokens, "TOKENS"))) {
                var reply = post("/api/client-memberships/purchase", fixtures.tokenForClient(buyer.getKey()), null,
                        "{\"clientProfileId\":" + buyer.getKey() + ",\"membershipTierId\":" + tier
                                + ",\"paymentMethod\":\"" + buyer.getValue() + "\"}");
                assertThat(reply.status()).as(reply.body()).isEqualTo(201);
            }
            String entitlement = "SELECT membership_tier_id || '/' || gym_id || '/' || expires_at::date || '/' "
                    + "|| payment_confirmation_status || '/' || price_paid || '/' || settlement_status "
                    + "FROM client_memberships WHERE client_profile_id = ?";
            assertThat(jdbc.queryForObject(entitlement, String.class, tokens))
                    .isEqualTo(jdbc.queryForObject(entitlement, String.class, card));
            assertThat(balance(tokens)).isEqualTo(3);
            assertThat(fixtures.platformBalance()).as("both fees held in admin credit")
                    .isEqualByComparingTo(escrow.add(new BigDecimal("2000.00")));
        }

        @Test
        @DisplayName("cash is refused on every checkout")
        void cashRefused() {
            Long client = fixtures.client();
            String token = fixtures.tokenForClient(client);
            Long cls = fixtures.classSchedule(fixtures.gym(), 5);
            Long tier = fixtures.membershipTier(fixtures.gym(), new BigDecimal("400.00"));
            Long pkg = fixtures.coachPackage(fixtures.coach(), new BigDecimal("900.00"));

            for (HttpReply r : List.of(
                    bookSession(client, fixtures.slot(fixtures.coach(), 1), "CASH"),
                    post("/api/classes/" + cls + "/registrations", token, null,
                            "{\"clientProfileId\":" + client + ",\"paymentMethod\":\"CASH\"}"),
                    post("/api/client-packages/purchase", token, null,
                            "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkg + ",\"paymentMethod\":\"CASH\"}"),
                    post("/api/client-memberships/purchase", token, null,
                            "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"CASH\"}"))) {
                assertThat(r.status()).as(r.body()).isEqualTo(400);
                assertThat(r.body()).contains("Cash is no longer accepted");
            }
            assertThat(jdbc.queryForObject("SELECT (SELECT count(*) FROM bookings WHERE client_profile_id = ?) "
                    + "+ (SELECT count(*) FROM class_registrations WHERE client_profile_id = ?) "
                    + "+ (SELECT count(*) FROM client_packages WHERE client_profile_id = ?) "
                    + "+ (SELECT count(*) FROM client_memberships WHERE client_profile_id = ?)",
                    Long.class, client, client, client, client)).isZero();
        }

        @Test
        @DisplayName("race: two sessions at once on Tokens for one — one is booked, the balance never goes below zero")
        void concurrentSpendingSpendsOnce() {
            Long client = fixtures.client();
            fixtures.tokens(client, 5);
            Long coach = fixtures.coach();
            Long a = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0));
            Long b = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(15, 0));
            var turn = new java.util.concurrent.atomic.AtomicInteger();

            var attempts = race(2, () -> {
                var r = bookSession(client, turn.getAndIncrement() == 0 ? a : b, "TOKENS");
                if (r.status() != 201) throw new IllegalStateException(r.body());
                return r;
            });

            assertThat(successes(attempts)).isEqualTo(1);
            assertThat(balance(client)).isZero();
            assertThat(ledgerRows(client, "PAYMENT")).isEqualTo(1);
        }
    }

    // ── the locked value ─────────────────────────────────────────────────────

    @Test
    @DisplayName("value locked at purchase: Tokens bought at 100 pay 250 with 3; after a raise to 125, new Tokens pay it with 2")
    void valueLockedWhenBought() {
        Long early = fixtures.client();
        fixtures.tokens(early, 10);                   // at 100
        fixtures.tokenValue(new BigDecimal("125.00"));
        Long late = fixtures.client();
        fixtures.tokens(late, 10);                    // at 125

        Long coach = fixtures.coach();
        fixtures.priceSessions(coach, new BigDecimal("250.00"));
        assertThat(bookSession(early, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0)), "TOKENS")
                .status()).isEqualTo(201);
        assertThat(bookSession(late, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(15, 0)), "TOKENS")
                .status()).isEqualTo(201);

        assertThat(balance(early)).as("ceil(250 / 100)").isEqualTo(7);
        assertThat(balance(late)).as("250 / 125").isEqualTo(8);
    }

    // ── refunds ──────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("refunds")
    class Refunds {

        @Test
        @DisplayName("a coach cancelling a Token session returns every Token, once — never EGP")
        void coachCancelReturnsTokens() {
            Long client = fixtures.client();
            fixtures.tokens(client, 5);
            Long coach = fixtures.coach();
            Long booking = number(bookSession(client, fixtures.slot(coach, 1), "TOKENS").body(), "\"id\":(\\d+)");
            assertThat(balance(client)).isZero();

            var cancel = patch("/api/bookings/" + booking + "/coach-cancel", fixtures.tokenForCoach(coach), null);
            assertThat(cancel.status()).as(cancel.body()).isEqualTo(200);
            assertThat(balance(client)).isEqualTo(5);
            assertThat(fixtures.clientBalance(client)).isEqualByComparingTo("0");

            assertThat(patch("/api/bookings/" + booking + "/coach-cancel", fixtures.tokenForCoach(coach), null).status())
                    .isEqualTo(409);
            assertThat(balance(client)).as("not twice").isEqualTo(5);
            assertThat(ledgerRows(client, "REFUND")).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT sum(units_remaining) FROM token_lots WHERE client_profile_id = ?",
                    Integer.class, client)).as("back into the lots they came from").isEqualTo(5);
        }

        @Test
        @DisplayName("admin refunding a cancelled Token booking returns Tokens; a second refund is refused")
        void adminRefundOnce() {
            Long client = fixtures.client();
            fixtures.tokens(client, 5);
            Long booking = number(bookSession(client, fixtures.slot(fixtures.coach(), 1), "TOKENS").body(),
                    "\"id\":(\\d+)");
            String admin = fixtures.adminToken();
            assertThat(patch("/api/admin/bookings/" + booking + "/status", admin,
                    "{\"status\":\"CANCELLED\",\"reason\":\"IT\"}").status()).isEqualTo(200);

            var refund = post("/api/admin/bookings/" + booking + "/refund", admin, null, "{}");
            assertThat(refund.status()).as(refund.body()).isEqualTo(200);
            assertThat(balance(client)).isEqualTo(5);
            assertThat(post("/api/admin/bookings/" + booking + "/refund", admin, null, "{}").status()).isEqualTo(409);
            assertThat(balance(client)).isEqualTo(5);
        }

        @Test
        @DisplayName("a card session's refund still goes to EGP My Credit")
        void cardRefundStaysEgp() {
            Long client = fixtures.client();
            Long coach = fixtures.coach();
            Long booking = number(bookSession(client, fixtures.slot(coach, 1), "VISA").body(), "\"id\":(\\d+)");
            patch("/api/bookings/" + booking + "/coach-cancel", fixtures.tokenForCoach(coach), null);
            assertThat(fixtures.clientBalance(client)).isEqualByComparingTo("500.00");
            assertThat(balance(client)).isZero();
        }

        @Test
        @DisplayName("a Token membership sent back to the client in full comes back as Tokens and ends the membership")
        void membershipSendToClient() {
            Long gym = fixtures.gym();
            Long tier = fixtures.membershipTier(gym, new BigDecimal("1000.00"));
            Long client = fixtures.client();
            fixtures.tokens(client, 10);
            assertThat(post("/api/client-memberships/purchase", fixtures.tokenForClient(client), null,
                    "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"TOKENS\"}")
                    .status()).isEqualTo(201);
            Long membership = jdbc.queryForObject("SELECT id FROM client_memberships WHERE client_profile_id = ?",
                    Long.class, client);

            var sent = post("/api/admin/payouts/memberships/" + membership + "/send-to-client", fixtures.adminToken(),
                    null, "{\"amount\":1000,\"reason\":\"IT\"}");
            assertThat(sent.status()).as(sent.body()).isEqualTo(200);
            assertThat(balance(client)).isEqualTo(10);
            assertThat(fixtures.clientBalance(client)).isEqualByComparingTo("0");
            assertThat(jdbc.queryForObject("SELECT expires_at <= now() FROM client_memberships WHERE id = ?",
                    Boolean.class, membership)).isTrue();
        }
    }

    @Test
    @DisplayName("race: a Token session's 50% dispute refund redeemed six times at once pays once — 2 of the 5 Tokens back")
    void disputeRedeemRacePaysOnce() {
        Long client = fixtures.client();
        fixtures.tokens(client, 5);
        Long booking = number(bookSession(client, fixtures.slot(fixtures.coach(), 1), "TOKENS").body(), "\"id\":(\\d+)");
        jdbc.update("UPDATE bookings SET status = 'COMPLETED' WHERE id = ?", booking);
        Long clientUser = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
        Long dispute = jdbc.queryForObject("INSERT INTO disputes (booking_id, raised_by_user_id, reason, status, "
                + "created_at) VALUES (?, ?, 'IT', 'OPEN', now()) RETURNING id", Long.class, booking, clientUser);
        var resolved = patch("/api/disputes/" + dispute + "/resolve", fixtures.adminToken(),
                "{\"resolutionNotes\":\"IT\",\"refundIssued\":true,\"refundPercentage\":50}");
        assertThat(resolved.status()).as(resolved.body()).isEqualTo(200);
        String token = fixtures.tokenForClient(client);

        var attempts = race(6, () -> {
            var r = patch("/api/disputes/" + dispute + "/redeem", token, null);
            if (r.status() != 200) throw new IllegalStateException(r.status() + " " + r.body());
            return r;
        });

        assertThat(successes(attempts)).isEqualTo(1);
        assertThat(balance(client)).isEqualTo(2);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo("0");
    }

    // ── admin ────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("admin")
    class Admin {

        @Test
        @DisplayName("an adjustment needs a reason, is recorded with the admin, and cannot take a balance below zero")
        void adjustments() {
            Long client = fixtures.client();
            String admin = fixtures.adminToken();
            String path = "/api/admin/tokens/clients/" + client + "/adjustments";

            assertThat(post(path, admin, null, "{\"amount\":10}").status()).isEqualTo(400);
            assertThat(post(path, admin, null, "{\"amount\":0,\"reason\":\"x\"}").status()).isEqualTo(400);
            var added = post(path, admin, null, "{\"amount\":10,\"reason\":\"Customer support compensation\"}");
            assertThat(added.status()).as(added.body()).isEqualTo(201);
            assertThat(added.body()).contains("\"balanceBefore\":0,\"balanceAfter\":10");
            assertThat(balance(client)).isEqualTo(10);

            assertThat(post(path, admin, null, "{\"amount\":-11,\"reason\":\"too much\"}").status()).isEqualTo(409);
            assertThat(post(path, admin, null, "{\"amount\":-4,\"reason\":\"correction\"}").status()).isEqualTo(201);
            assertThat(balance(client)).isEqualTo(6);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM token_transactions WHERE client_profile_id = ? "
                    + "AND type IN ('ADMIN_CREDIT', 'ADMIN_DEBIT') AND created_by IS NOT NULL AND description IS NOT NULL",
                    Long.class, client)).isEqualTo(2);
        }

        @Test
        @DisplayName("only admin adjusts or reprices: a client, a coach and a gym are refused")
        void onlyAdmin() {
            Long client = fixtures.client();
            String body = "{\"amount\":1000,\"reason\":\"free money\"}";
            for (String token : List.of(fixtures.tokenForClient(client), fixtures.tokenForCoach(fixtures.coach()),
                    fixtures.tokenForGymManager(fixtures.gym()))) {
                assertThat(post("/api/admin/tokens/clients/" + client + "/adjustments", token, null, body).status())
                        .isEqualTo(403);
                assertThat(put("/api/admin/tokens/settings", token, "{\"tokenValueEgp\":1}").status()).isEqualTo(403);
                assertThat(post("/api/admin/tokens/packages", token, null, "{\"tokens\":100000,\"priceEgp\":1}").status())
                        .isEqualTo(403);
            }
            assertThat(balance(client)).isZero();
        }

        @Test
        @DisplayName("repricing changes only Tokens bought afterwards, and is refused for nonsense values")
        void repricing() {
            String admin = fixtures.adminToken();
            assertThat(put("/api/admin/tokens/settings", admin, "{\"tokenValueEgp\":0}").status()).isEqualTo(400);
            assertThat(put("/api/admin/tokens/settings", admin, "{\"tokenValueEgp\":-5}").status()).isEqualTo(400);
            var ok = put("/api/admin/tokens/settings", admin, "{\"tokenValueEgp\":120}");
            assertThat(ok.status()).as(ok.body()).isEqualTo(200);
            assertThat(httpGet("/api/tokens/store", admin).body()).contains("\"tokenValueEgp\":120");
        }
    }

    // ── what the provider is owed, and admin settling it (2026-09-26) ───────

    private static com.fasterxml.jackson.databind.JsonNode queueRow(String body, String source, Long id) {
        try {
            for (var row : new com.fasterxml.jackson.databind.ObjectMapper().readTree(body)) {
                if (source.equals(row.get("source").asText()) && id.equals(row.get("id").asLong())) return row;
            }
            return null;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Long paymentOf(String column, Long id) {
        return jdbc.queryForObject("SELECT id FROM payments WHERE " + column + " = ?", Long.class, id);
    }

    @Nested
    @DisplayName("provider revenue from Tokens")
    class ProviderRevenue {

        @Test
        @DisplayName("a Token session is the coach's pending money, traced to the Tokens paid; admin settles it once")
        void coachPendingThenSettledOnce() {
            Long client = fixtures.client();
            fixtures.tokens(client, 20);
            Long coach = fixtures.coach();
            Long booking = number(bookSession(client, fixtures.slot(coach, 1), "TOKENS").body(), "\"id\":(\\d+)");
            assertThat(balance(client)).isEqualTo(15);
            Long paymentId = paymentOf("booking_id", booking);
            BigDecimal coachShare = jdbc.queryForObject("SELECT coach_payout_amount FROM payments WHERE id = ?",
                    BigDecimal.class, paymentId);
            assertThat(coachShare).as("the coach's share of the 500 EGP").isPositive();

            String admin = fixtures.adminToken();
            var row = queueRow(httpGet("/api/admin/payouts", admin).body(), "PAYMENT", paymentId);
            assertThat(row).as("in admin's payout queue").isNotNull();
            assertThat(row.get("tokensPaid").asInt()).isEqualTo(5);
            assertThat(row.get("tokensRefunded").asInt()).isZero();
            assertThat(row.get("coachProfileId").asLong()).isEqualTo(coach);
            assertThat(new BigDecimal(row.get("coachAmount").asText())).isEqualByComparingTo(coachShare);
            assertThat(row.get("coachStatus").asText()).isEqualTo("READY");
            assertThat(httpGet("/api/coaches/" + coach + "/payouts/waiting", fixtures.tokenForCoach(coach)).body())
                    .as("the coach sees it waiting").contains("\"amount\":" + coachShare.stripTrailingZeros().toPlainString());

            // Only admin settles.
            assertThat(post("/api/admin/payouts/payments/" + paymentId + "/send", fixtures.tokenForClient(client),
                    null, "{}").status()).isEqualTo(403);
            assertThat(post("/api/admin/payouts/payments/" + paymentId + "/send", fixtures.tokenForCoach(coach),
                    null, "{}").status()).isEqualTo(403);

            BigDecimal before = fixtures.coachBalance(coach);
            var send = post("/api/admin/payouts/payments/" + paymentId + "/send?share=COACH", admin, null,
                    "{\"reason\":\"IT settle\"}");
            assertThat(send.status()).as(send.body()).isEqualTo(200);
            assertThat(fixtures.coachBalance(coach)).isEqualByComparingTo(before.add(coachShare));
            assertThat(post("/api/admin/payouts/payments/" + paymentId + "/send?share=COACH", admin, null, "{}").status())
                    .as("never settled twice").isEqualTo(409);
            assertThat(fixtures.coachBalance(coach)).isEqualByComparingTo(before.add(coachShare));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_transactions WHERE payment_id = ? "
                    + "AND type = 'COACH_PAYOUT'", Long.class, paymentId)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM payout_events WHERE payment_id = ? "
                    + "AND new_state = 'SENT'", Long.class, paymentId)).as("in settlement history").isEqualTo(1);
            assertThat(balance(client)).as("settling moves no Tokens").isEqualTo(15);
        }

        @Test
        @DisplayName("a gym class paid in Tokens is the gym's pending money; a card one shows no Tokens")
        void gymAttributionAndCardRows() {
            Long gym = fixtures.gym();
            Long cls = fixtures.classSchedule(gym, 5);
            Long tokenClient = fixtures.client();
            fixtures.tokens(tokenClient, 4);
            assertThat(post("/api/classes/" + cls + "/registrations", fixtures.tokenForClient(tokenClient), null,
                    "{\"clientProfileId\":" + tokenClient + ",\"paymentMethod\":\"TOKENS\"}").status()).isIn(200, 201);
            Long cardClient = fixtures.client();
            assertThat(post("/api/classes/" + cls + "/registrations", fixtures.tokenForClient(cardClient), null,
                    "{\"clientProfileId\":" + cardClient + ",\"paymentMethod\":\"VISA\"}").status()).isIn(200, 201);

            String sql = "SELECT p.id FROM payments p JOIN class_registrations r ON r.id = p.class_registration_id "
                    + "WHERE r.client_profile_id = ?";
            Long tokenPayment = jdbc.queryForObject(sql, Long.class, tokenClient);
            Long cardPayment = jdbc.queryForObject(sql, Long.class, cardClient);
            String body = httpGet("/api/admin/payouts", fixtures.adminToken()).body();

            var tokenRow = queueRow(body, "PAYMENT", tokenPayment);
            assertThat(tokenRow).isNotNull();
            assertThat(tokenRow.get("tokensPaid").asInt()).isEqualTo(1);
            assertThat(tokenRow.get("gymId").asLong()).isEqualTo(gym);
            assertThat(new BigDecimal(tokenRow.get("gymAmount").asText())).isPositive();

            var cardRow = queueRow(body, "PAYMENT", cardPayment);
            assertThat(cardRow).isNotNull();
            assertThat(cardRow.path("tokensPaid").isMissingNode() || cardRow.get("tokensPaid").isNull())
                    .as("paid by card: no Tokens").isTrue();
        }

        @Test
        @DisplayName("a Token membership is the gym's pending money, traced to its Tokens")
        void membershipRow() {
            Long client = fixtures.client();
            fixtures.tokens(client, 50);
            Long gym = fixtures.gym();
            Long tier = fixtures.membershipTier(gym, new BigDecimal("1000.00"));
            var reply = post("/api/client-memberships/purchase", fixtures.tokenForClient(client), null,
                    "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tier
                            + ",\"paymentMethod\":\"TOKENS\"}");
            assertThat(reply.status()).as(reply.body()).isEqualTo(201);
            Long membership = jdbc.queryForObject("SELECT id FROM client_memberships WHERE client_profile_id = ?",
                    Long.class, client);

            var row = queueRow(httpGet("/api/admin/payouts", fixtures.adminToken()).body(), "MEMBERSHIP", membership);
            assertThat(row).isNotNull();
            assertThat(row.get("tokensPaid").asInt()).isEqualTo(10);
            assertThat(row.get("gymId").asLong()).isEqualTo(gym);
        }

        @Test
        @DisplayName("a full Token refund takes the pending money off the queue: nothing left to settle")
        void refundRemovesPending() {
            Long client = fixtures.client();
            fixtures.tokens(client, 5);
            Long coach = fixtures.coach();
            Long booking = number(bookSession(client, fixtures.slot(coach, 1), "TOKENS").body(), "\"id\":(\\d+)");
            Long paymentId = paymentOf("booking_id", booking);
            assertThat(queueRow(httpGet("/api/admin/payouts", fixtures.adminToken()).body(), "PAYMENT", paymentId))
                    .isNotNull();

            assertThat(patch("/api/bookings/" + booking + "/coach-cancel", fixtures.tokenForCoach(coach), null).status())
                    .isEqualTo(200);
            assertThat(balance(client)).isEqualTo(5);
            assertThat(queueRow(httpGet("/api/admin/payouts", fixtures.adminToken()).body(), "PAYMENT", paymentId))
                    .as("nothing pending for the coach any more").isNull();
            assertThat(post("/api/admin/payouts/payments/" + paymentId + "/send", fixtures.adminToken(), null, "{}")
                    .status()).as("and it cannot be sent").isIn(404, 409);
        }
    }

    // ── the database's own guards ────────────────────────────────────────────

    @Test
    @DisplayName("the ledger is append-only and a wallet can never go below zero, whatever the application does")
    void databaseGuards() {
        Long client = fixtures.client();
        fixtures.tokens(client, 2);
        assertThatThrownBy(() -> jdbc.update("UPDATE token_transactions SET amount = 1000 WHERE client_profile_id = ?", client))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM token_transactions WHERE client_profile_id = ?", client))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("UPDATE token_wallets SET balance = -1 WHERE client_profile_id = ?", client))
                .hasMessageContaining("chk_token_wallets_balance");
        assertThatThrownBy(() -> jdbc.update("UPDATE token_lots SET units_remaining = -1 WHERE client_profile_id = ?", client))
                .hasMessageContaining("chk_token_lots_units");
    }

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
            throw new IllegalStateException(e);
        }
    }
}
