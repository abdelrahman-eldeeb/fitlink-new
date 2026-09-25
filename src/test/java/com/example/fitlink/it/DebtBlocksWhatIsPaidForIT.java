package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrPayload;
import com.example.fitlink.qr.service.QrRateLimiter;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner rule, 2026-09-19: a client in debt cannot use what they already paid
 * for either — the other half of OutstandingDebtIT, which covers buying.
 *
 * <p>While the client's credit balance is negative, the server refuses to
 * draw a pass (membership entry, package visit), to serve a session or class
 * code's image, and to redeem any of their codes at the in-app scanner — the
 * coach or gym is told why, as {@code CLIENT_IN_DEBT}, and the code is left
 * live so it works again once the debt is paid. The list of passes is
 * refused too, so the app shows what is owed instead of codes it cannot use.
 * Booking a session from an owned package and accepting a coach's
 * reschedule are refused as well. Cancelling and declining stay open.
 *
 * <p>Only an approved appeal lifts it. A pending appeal leaves the charge
 * standing, and so does a rejected one.
 */
class DebtBlocksWhatIsPaidForIT extends IntegrationTestBase {

    private static final String VERIFY = "/api/qr/verify";

    @Autowired private BookingService bookingService;
    @Autowired private QrCredentialService credentialService;
    @Autowired private QrCredentialRepository credentialRepository;
    @Autowired private QrRateLimiter rateLimiter;

    @BeforeEach
    void freshLimiter() {
        // A singleton that outlives the truncation, and ids restart at 1.
        rateLimiter.clear();
    }

    private Long book(Long clientId, Long slotId, String method) {
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                clientId, slotId, "IN_PERSON", null, null, null, null, false, false, method))).id();
    }

    private Long userOf(Long clientId) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, clientId);
    }

    /** Debt is a negative balance and nothing else (ClientDebtGuard). */
    private void owe(Long clientId, String amount) {
        jdbc.update("UPDATE client_profiles SET credit_balance = ? WHERE id = ?",
                new BigDecimal(amount).negate(), clientId);
    }

    /** What the client's screen would show for this session's code. */
    private String sessionPayload(Long bookingId) {
        return inTransaction(() -> QrPayload.of(credentialService.rawTokenFor(
                credentialRepository.findActiveByBookingId(bookingId).orElseThrow())));
    }

    private String sessionCodeStatus(Long bookingId) {
        return jdbc.queryForObject("SELECT status FROM qr_credentials WHERE booking_id = ? "
                + "ORDER BY id DESC LIMIT 1", String.class, bookingId);
    }

    private String payloadOf(String publicId) {
        return inTransaction(() -> QrPayload.of(credentialService.rawTokenFor(
                credentialRepository.findByPublicId(UUID.fromString(publicId)).orElseThrow())));
    }

    private HttpReply scan(String bearer, String payload) {
        return post(VERIFY, bearer, null, "{\"token\":\"" + payload + "\"}");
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

    private static void assertDebtRefusal(HttpReply reply) {
        assertThat(reply.status()).as(reply.body()).isEqualTo(409);
        assertThat(reply.body()).contains("\"error\":\"OUTSTANDING_DEBT\"");
    }

    private static void assertScanRefusedForDebt(HttpReply reply) {
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        assertThat(reply.body()).contains("\"status\":\"CLIENT_IN_DEBT\"");
    }

    private static String publicIdIn(String json) {
        var m = java.util.regex.Pattern.compile("\"publicId\":\"([^\"]+)\"").matcher(json);
        assertThat(m.find()).as(json).isTrue();
        return m.group(1);
    }

    @Test
    @DisplayName("in debt: no pass is drawn, no code image is served, and the scanner refuses the code with the reason")
    void debtBlocksPassesAndRedemption() {
        Long client = fixtures.client();
        Long user = userOf(client);
        String token = fixtures.tokenForClient(client);
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();

        // Everything bought and paid for before the debt.
        Long bookingId = book(client, fixtures.slot(coach, 1), "VISA");
        Long tier = fixtures.membershipTier(gym, new BigDecimal("400.00"));
        assertThat(post("/api/client-memberships/purchase", token, null,
                "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tier
                        + ",\"paymentMethod\":\"VISA\"}").status()).isEqualTo(201);
        Long membership = jdbc.queryForObject(
                "SELECT id FROM client_memberships WHERE client_profile_id = ?", Long.class, client);
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("900.00"));
        assertThat(post("/api/client-packages/purchase", token, null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkg
                        + ",\"paymentMethod\":\"VISA\"}").status()).isEqualTo(201);
        Long clientPackage = jdbc.queryForObject(
                "SELECT id FROM client_packages WHERE client_profile_id = ?", Long.class, client);
        // A gym-entry code drawn while the client was still clear.
        var drawnBefore = post("/api/users/" + user + "/memberships/" + membership + "/entry-pass",
                token, null, "{}");
        assertThat(drawnBefore.status()).as(drawnBefore.body()).isEqualTo(200);
        String entryPayload = payloadOf(publicIdIn(drawnBefore.body()));
        String sessionPayload = sessionPayload(bookingId);
        String sessionCodeId = jdbc.queryForObject(
                "SELECT public_id::text FROM qr_credentials WHERE booking_id = ?", String.class, bookingId);

        owe(client, "250.00");

        // No new pass, of either kind, and no image of a code already held.
        assertDebtRefusal(post("/api/users/" + user + "/memberships/" + membership + "/entry-pass",
                token, null, "{}"));
        assertDebtRefusal(post("/api/users/" + user + "/packages/" + clientPackage + "/pass",
                token, null, "{}"));
        assertDebtRefusal(get("/api/users/" + user + "/qr/" + sessionCodeId + "/image", token));
        // Nor the list of passes itself (owner, 2026-09-19): the app shows the
        // debt notice in its place.
        assertDebtRefusal(get("/api/users/" + user + "/qr", token));

        // The scanner refuses both codes and says why; neither is spent.
        assertScanRefusedForDebt(scan(fixtures.tokenForCoach(coach), sessionPayload));
        assertThat(sessionCodeStatus(bookingId)).isEqualTo("ACTIVE");
        assertScanRefusedForDebt(scan(fixtures.tokenForGymManager(gym), entryPayload));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM qr_scan_events WHERE outcome = 'CLIENT_IN_DEBT'",
                Integer.class)).isEqualTo(2);
        assertThat(fixtures.loyaltyPoints(client)).as("no points for a refused scan").isZero();

        // Paid off: the same session code now redeems.
        owe(client, "0");
        var redeemed = scan(fixtures.tokenForCoach(coach), sessionPayload);
        assertThat(redeemed.body()).contains("\"status\":\"VALID\"");
        assertThat(sessionCodeStatus(bookingId)).isEqualTo("USED");
        assertThat(get("/api/users/" + user + "/qr", token).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("in debt: booking from an owned package and accepting a coach's reschedule are refused; declining and cancelling work")
    void debtBlocksUsingPackagesAndAnsweringReschedules() {
        Long client = fixtures.client();
        String token = fixtures.tokenForClient(client);
        Long coach = fixtures.coach();
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("900.00"));
        assertThat(post("/api/client-packages/purchase", token, null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkg
                        + ",\"paymentMethod\":\"VISA\"}").status()).isEqualTo(201);
        Long clientPackage = jdbc.queryForObject(
                "SELECT id FROM client_packages WHERE client_profile_id = ?", Long.class, client);
        Long bookingId = book(client, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(8, 0)), "VISA");
        Long packageSlot = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(12, 0));
        Long firstMove = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(15, 0));
        Long secondMove = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(18, 0));
        String coachToken = fixtures.tokenForCoach(coach);

        owe(client, "250.00");

        assertDebtRefusal(post("/api/bookings", token, null,
                "{\"clientProfileId\":" + client + ",\"availabilitySlotId\":" + packageSlot
                        + ",\"sessionType\":\"IN_PERSON\",\"clientPackageId\":" + clientPackage + "}"));

        // The coach asks to move the session; the client can't take the new time...
        var proposed = post("/api/bookings/" + bookingId + "/reschedule-requests", coachToken, null,
                "{\"proposedSlotId\":" + firstMove + "}");
        assertThat(proposed.status()).as(proposed.body()).isEqualTo(201);
        Long first = jdbc.queryForObject("SELECT id FROM reschedule_requests WHERE booking_id = ? "
                + "AND proposed_slot_id = ?", Long.class, bookingId, firstMove);
        assertDebtRefusal(patch("/api/reschedule-requests/" + first + "/approve", token, null));
        assertThat(jdbc.queryForObject("SELECT availability_slot_id FROM bookings WHERE id = ?",
                Long.class, bookingId)).as("the session did not move").isNotEqualTo(firstMove);

        // ...but can say no.
        var declined = patch("/api/reschedule-requests/" + first + "/reject", token, null);
        assertThat(declined.status()).as(declined.body()).isEqualTo(200);

        // Paid off, the next proposal can be accepted.
        owe(client, "0");
        assertThat(post("/api/bookings/" + bookingId + "/reschedule-requests", coachToken, null,
                "{\"proposedSlotId\":" + secondMove + "}").status()).isEqualTo(201);
        Long second = jdbc.queryForObject("SELECT id FROM reschedule_requests WHERE booking_id = ? "
                + "AND proposed_slot_id = ?", Long.class, bookingId, secondMove);
        var accepted = patch("/api/reschedule-requests/" + second + "/approve", token, null);
        assertThat(accepted.status()).as(accepted.body()).isEqualTo(200);

        // Cancelling stays open while in debt.
        owe(client, "250.00");
        var cancelled = patch("/api/bookings/" + bookingId + "/cancel", token, null);
        assertThat(cancelled.status()).as(cancelled.body()).isEqualTo(200);
    }

    /** An unpaid 500 EGP fee on a card session that ended ten minutes ago — the
     *  shape of debt cash used to leave (cash was removed in phase_bu), written
     *  straight into the penalty ledger. With a coach of its own — one session
     *  per coach per day. */
    private Long unpaidFee(Long client) {
        Long booking = book(client, fixtures.slot(fixtures.coach(), 1), "VISA");
        jdbc.update("UPDATE bookings SET scheduled_start = now() - interval '70 minute', "
                + "scheduled_end = now() - interval '10 minute' WHERE id = ?", booking);
        Long chargeId = jdbc.queryForObject("INSERT INTO penalty_charges (client_profile_id, booking_id, amount, "
                + "paid, created_at, payer_type) VALUES (?, ?, 500.00, false, now(), 'CLIENT') RETURNING id",
                Long.class, client, booking);
        jdbc.update("UPDATE client_profiles SET credit_balance = credit_balance - 500.00 WHERE id = ?", client);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo("-500.00");
        return chargeId;
    }

    private Long appeal(Long client, Long chargeId) {
        var filed = post("/api/penalty-charges/" + chargeId + "/appeals", fixtures.tokenForClient(client), null,
                "{\"userId\":" + userOf(client) + ",\"reason\":\"I paid the coach in person\"}");
        assertThat(filed.status()).as(filed.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM penalty_appeals WHERE penalty_charge_id = ?",
                Long.class, chargeId);
    }

    @Test
    @DisplayName("a pending appeal does not lift the block on held codes; an approved one does")
    void onlyAnApprovedAppealLiftsTheBlock() {
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        Long bookingId = book(client, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0)), "VISA");
        String payload = sessionPayload(bookingId);
        Long appealId = appeal(client, unpaidFee(client));

        assertScanRefusedForDebt(scan(fixtures.tokenForCoach(coach), payload));

        var approved = patch("/api/admin/penalty-appeals/" + appealId + "/respond", fixtures.adminToken(),
                "{\"decision\":\"APPROVED\",\"adminNotes\":\"IT\"}");
        assertThat(approved.status()).as(approved.body()).isEqualTo(200);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(BigDecimal.ZERO);

        assertThat(scan(fixtures.tokenForCoach(coach), payload).body()).contains("\"status\":\"VALID\"");
    }

    @Test
    @DisplayName("a rejected appeal leaves the charge, and the block, standing")
    void aRejectedAppealKeepsTheBlock() {
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        Long bookingId = book(client, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0)), "VISA");
        String payload = sessionPayload(bookingId);
        Long appealId = appeal(client, unpaidFee(client));

        var rejected = patch("/api/admin/penalty-appeals/" + appealId + "/respond", fixtures.adminToken(),
                "{\"decision\":\"REJECTED\",\"adminNotes\":\"IT\"}");
        assertThat(rejected.status()).as(rejected.body()).isEqualTo(200);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo("-500.00");

        assertScanRefusedForDebt(scan(fixtures.tokenForCoach(coach), payload));
        assertThat(sessionCodeStatus(bookingId)).isEqualTo("ACTIVE");
    }
}
