package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.service.CashPaymentService;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrPayload;
import com.example.fitlink.qr.service.QrRateLimiter;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The booking lifecycle (owner decision 2026-09-23), over HTTP, against
 * Postgres: UPCOMING → ACTIVE at the start time → ATTENDED on the QR scan →
 * COMPLETED only when the coach says so; CANCELLED and NO_SHOW set by an admin,
 * final, and seen by nobody else.
 *
 * <p>One in-person session, paid by card, with a coach who works at a gym — so
 * there is a client, a coach, a gym and an admin looking at the same booking.
 * The clock is moved by moving the session, not the JVM.
 */
class BookingLifecycleIT extends IntegrationTestBase {

    @Autowired private BookingService bookingService;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private QrCredentialService credentialService;
    @Autowired private QrRateLimiter rateLimiter;
    @Autowired private CashPaymentService cashPaymentService;
    @Autowired private ObjectMapper json;

    private Long gymId;
    private Long coachId;
    private Long clientId;
    private Long bookingId;
    private int day = 0;

    @BeforeEach
    void aClientBooksACoachAtAGym() {
        rateLimiter.clear();
        gymId = fixtures.gym();
        coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);
        clientId = fixtures.client();
        bookingId = book(clientId, "VISA");
    }

    // ── the normal lifecycle ─────────────────────────────────────────────────

    @Test
    @DisplayName("1/2/3 — UPCOMING before the start; ACTIVE at it, with no scan and no coach action")
    void upcomingThenActive() {
        assertThat(adminStatus(bookingId)).isEqualTo("UPCOMING");
        assertThat(ownListStatus("client")).isEqualTo("UPCOMING");

        startsIn(-5);
        assertThat(adminStatus(bookingId)).isEqualTo("ACTIVE");
        assertThat(ownListStatus("client")).isEqualTo("ACTIVE");
        assertThat(ownListStatus("coach")).isEqualTo("ACTIVE");
        assertThat(ids(adminList("?status=ACTIVE"))).contains(bookingId);
        assertThat(ids(adminList("?status=UPCOMING"))).doesNotContain(bookingId);
    }

    @Test
    @DisplayName("4/5/6 — a scan makes it ATTENDED, not COMPLETED; the end time passing changes nothing")
    void scanAttendsButDoesNotComplete() {
        startsIn(-17);
        assertThat(scan(fixtures.tokenForCoach(coachId)).body()).contains("\"status\":\"VALID\"");

        assertThat(adminStatus(bookingId)).isEqualTo("ATTENDED");
        assertThat(detail(bookingId).path("scannedAt").isNull()).isFalse();

        endedAgo(120);
        assertThat(adminStatus(bookingId)).isEqualTo("ATTENDED");
        assertThat(ownListStatus("client")).isEqualTo("ATTENDED");
        assertThat(jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingId))
                .isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("a scan before the start goes straight from UPCOMING to ATTENDED")
    void earlyScanSkipsActive() {
        assertThat(adminStatus(bookingId)).isEqualTo("UPCOMING");
        scan(fixtures.tokenForCoach(coachId));
        assertThat(adminStatus(bookingId)).isEqualTo("ATTENDED");
    }

    @Test
    @DisplayName("7 — the coach marks an attended session completed; a second tap changes nothing")
    void coachCompletes() {
        startsIn(-30);
        scan(fixtures.tokenForCoach(coachId));

        HttpReply first = complete(fixtures.tokenForCoach(coachId));
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.body()).contains("\"lifecycleStatus\":\"COMPLETED\"");
        LocalDateTime completedAt = jdbc.queryForObject(
                "SELECT completed_at FROM bookings WHERE id = ?", LocalDateTime.class, bookingId);

        HttpReply second = complete(fixtures.tokenForCoach(coachId));
        assertThat(second.status()).isEqualTo(200);
        assertThat(second.body()).contains("\"lifecycleStatus\":\"COMPLETED\"");
        assertThat(jdbc.queryForObject("SELECT completed_at FROM bookings WHERE id = ?", LocalDateTime.class, bookingId))
                .isEqualTo(completedAt);
        assertThat(ownListStatus("client")).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("the coach can't complete a session nobody checked in to")
    void noCompletionWithoutAttendance() {
        startsIn(-30);
        HttpReply reply = complete(fixtures.tokenForCoach(coachId));
        assertThat(reply.status()).isEqualTo(409);
        assertThat(reply.body()).contains("hasn't been scanned");
        assertThat(adminStatus(bookingId)).isEqualTo("ACTIVE");
    }

    // ── admin: cancel and no-show ────────────────────────────────────────────

    @Test
    @DisplayName("8/10/17 — admin cancels: gone from client, coach and gym lists; stays CANCELLED; money untouched")
    void adminCancel() {
        BigDecimal balanceBefore = fixtures.clientBalance(clientId);
        HttpReply reply = setStatus(bookingId, "CANCELLED", fixtures.adminToken());
        assertThat(reply.status()).isEqualTo(200);

        assertThat(adminStatus(bookingId)).isEqualTo("CANCELLED");
        assertInvisibleToEveryoneButAdmin(bookingId);

        // No money moved: the card payment is still there, still held.
        assertThat(jdbc.queryForObject("SELECT status || '/' || settlement_status FROM payments WHERE booking_id = ?",
                String.class, bookingId)).isEqualTo("COMPLETED/HELD");
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(balanceBefore);

        // Time passing and a scan change nothing.
        startsIn(-10);
        assertThat(scan(fixtures.tokenForCoach(coachId)).body()).doesNotContain("\"status\":\"VALID\"");
        endedAgo(60);
        assertThat(adminStatus(bookingId)).isEqualTo("CANCELLED");
        assertThat(complete(fixtures.tokenForCoach(coachId)).status()).isEqualTo(409);
        assertThat(adminStatus(bookingId)).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("9/11/15 — admin no-show: one strike however many taps; hidden; can't be scanned or completed")
    void adminNoShow() {
        startsIn(-20);
        String admin = fixtures.adminToken();
        assertThat(setStatus(bookingId, "NO_SHOW", admin).status()).isEqualTo(200);
        assertThat(setStatus(bookingId, "NO_SHOW", admin).status()).isEqualTo(200);

        assertThat(strikes()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM booking_status_changes WHERE booking_id = ?",
                Integer.class, bookingId)).isEqualTo(1);
        assertThat(adminStatus(bookingId)).isEqualTo("NO_SHOW");
        assertInvisibleToEveryoneButAdmin(bookingId);

        // Refused — the scanner is only ever told "invalid", never why.
        assertThat(scan(fixtures.tokenForCoach(coachId)).body()).doesNotContain("\"status\":\"VALID\"");
        assertThat(jdbc.queryForObject("SELECT attended_at FROM bookings WHERE id = ?",
                LocalDateTime.class, bookingId)).isNull();
        endedAgo(60);
        assertThat(complete(fixtures.tokenForCoach(coachId)).status()).isEqualTo(409);
        assertThat(adminStatus(bookingId)).isEqualTo("NO_SHOW");

        // 17 — its payment is still there, held: nothing moved by itself. Since
        // 2026-09-25 admin may still send it (an override, admin's call); the
        // booking stays NO_SHOW either way (PayoutOverrideIT).
        Long paymentId = jdbc.queryForObject("SELECT id FROM payments WHERE booking_id = ?", Long.class, bookingId);
        assertThat(jdbc.queryForObject("SELECT settlement_status FROM payments WHERE id = ?", String.class, paymentId))
                .isEqualTo("HELD");
        assertThat(post("/api/admin/payouts/payments/" + paymentId + "/send", admin, null, "{}").status())
                .isEqualTo(200);
        assertThat(adminStatus(bookingId)).isEqualTo("NO_SHOW");
    }

    @Test
    @DisplayName("a check-in can be corrected to a no-show — one strike, and the scanned session is not taken twice")
    void attendedCanBeCorrectedToNoShow() {
        startsIn(-20);
        scan(fixtures.tokenForCoach(coachId));
        assertThat(setStatus(bookingId, "NO_SHOW", fixtures.adminToken()).status()).isEqualTo(200);
        assertThat(strikes()).isEqualTo(1);
        assertThat(adminStatus(bookingId)).isEqualTo("NO_SHOW");
    }

    @Test
    @DisplayName("admin refunds a no-show by hand, once — the payment is reversed into My Credit")
    void manualRefund() {
        startsIn(-20);
        String admin = fixtures.adminToken();
        setStatus(bookingId, "NO_SHOW", admin);
        BigDecimal before = fixtures.clientBalance(clientId);

        HttpReply refund = post("/api/admin/bookings/" + bookingId + "/refund", admin, null, "{}");
        assertThat(refund.status()).isEqualTo(200);
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(before.add(new BigDecimal("500.00")));
        assertThat(jdbc.queryForObject("SELECT status FROM payments WHERE booking_id = ?", String.class, bookingId))
                .isEqualTo("REFUNDED");

        assertThat(post("/api/admin/bookings/" + bookingId + "/refund", admin, null, "{}").status()).isEqualTo(409);
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(before.add(new BigDecimal("500.00")));

        // Reopened and closed again, it still refunds nothing a second time.
        assertThat(setStatus(bookingId, "ACTIVE", admin).status()).isEqualTo(200);
        assertThat(setStatus(bookingId, "CANCELLED", admin).status()).isEqualTo(200);
        assertThat(post("/api/admin/bookings/" + bookingId + "/refund", admin, null, "{}").status()).isEqualTo(409);
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(before.add(new BigDecimal("500.00")));
    }

    @Test
    @DisplayName("admin toggles a completed booking through every status and back; strikes and money stay right")
    void toggleThroughEveryStatus() {
        String admin = fixtures.adminToken();
        startsIn(-30);
        scan(fixtures.tokenForCoach(coachId));
        complete(fixtures.tokenForCoach(coachId));
        BigDecimal balance = fixtures.clientBalance(clientId);

        for (String status : List.of("CANCELLED", "NO_SHOW", "ATTENDED", "NO_SHOW", "ACTIVE", "COMPLETED",
                "CANCELLED", "ACTIVE", "ATTENDED", "COMPLETED")) {
            HttpReply reply = setStatus(bookingId, status, admin);
            assertThat(reply.status()).as("-> " + status + ": " + reply.body()).isEqualTo(200);
            assertThat(adminStatus(bookingId)).isEqualTo(status);
            assertThat(strikes()).as("strikes while " + status).isEqualTo(status.equals("NO_SHOW") ? 1 : 0);
        }
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(balance);
        assertThat(ownListStatus("client")).isEqualTo("COMPLETED");
        // Upcoming and Active are both "live, not checked in"; the start time
        // decides which it shows, whichever one the admin pressed.
        startsIn(60);
        assertThat(setStatus(bookingId, "ACTIVE", admin).status()).isEqualTo(200);
        assertThat(adminStatus(bookingId)).isEqualTo("UPCOMING");
        startsIn(-5);
        assertThat(adminStatus(bookingId)).isEqualTo("ACTIVE");
        assertThat(setStatus(bookingId, "UPCOMING", admin).status()).isEqualTo(200);
        assertThat(adminStatus(bookingId)).isEqualTo("ACTIVE");
        // Pressing the one it already is changes nothing and writes no history.
        int history = jdbc.queryForObject("SELECT COUNT(*) FROM booking_status_changes WHERE booking_id = ?",
                Integer.class, bookingId);
        assertThat(setStatus(bookingId, "ACTIVE", admin).status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM booking_status_changes WHERE booking_id = ?",
                Integer.class, bookingId)).isEqualTo(history);
    }

    @Test
    @DisplayName("admin can restore a booking they or the client cancelled — the client's refund is not undone")
    void corrections() {
        String admin = fixtures.adminToken();
        setStatus(bookingId, "CANCELLED", admin);
        assertThat(setStatus(bookingId, "UPCOMING", admin).status()).isEqualTo(200);
        assertThat(adminStatus(bookingId)).isEqualTo("UPCOMING");
        assertThat(ownListStatus("client")).isEqualTo("UPCOMING");

        Long other = book(clientId, "VISA");
        assertThat(patch("/api/bookings/" + other + "/cancel", fixtures.tokenForClient(clientId), null).status())
                .isEqualTo(200);
        BigDecimal refunded = fixtures.clientBalance(clientId);
        assertThat(setStatus(other, "UPCOMING", admin).status()).isEqualTo(200);
        assertThat(ownListStatus("client")).isEqualTo("UPCOMING");
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(refunded);
    }

    @Test
    @DisplayName("12 — admin sees every status, and each filter finds its own")
    void adminSeesAllSix() {
        String admin = fixtures.adminToken();
        Long upcoming = bookingId;
        Long active = book(clientId, "VISA");
        Long attended = book(clientId, "VISA");
        Long completed = book(clientId, "VISA");
        Long cancelled = book(clientId, "VISA");
        Long noShow = book(clientId, "VISA");
        for (Long id : List.of(active, attended, completed, noShow)) startsIn(id, -15);
        scan(attended, fixtures.tokenForCoach(coachId));
        scan(completed, fixtures.tokenForCoach(coachId));
        assertThat(patch("/api/bookings/" + completed + "/complete", fixtures.tokenForCoach(coachId), null).status())
                .isEqualTo(200);
        setStatus(cancelled, "CANCELLED", admin);
        setStatus(noShow, "NO_SHOW", admin);

        assertThat(ids(adminList(""))).contains(upcoming, active, attended, completed, cancelled, noShow);
        assertThat(ids(adminList("?status=UPCOMING"))).contains(upcoming).doesNotContain(active, attended, completed, cancelled, noShow);
        assertThat(ids(adminList("?status=ACTIVE"))).containsExactly(active);
        assertThat(ids(adminList("?status=ATTENDED"))).containsExactly(attended);
        assertThat(ids(adminList("?status=COMPLETED"))).containsExactly(completed);
        assertThat(ids(adminList("?status=CANCELLED"))).containsExactly(cancelled);
        assertThat(ids(adminList("?status=NO_SHOW"))).containsExactly(noShow);

        // 13 — the client's own list never has the last two.
        assertThat(ids(get("/api/bookings/client/" + clientId, fixtures.tokenForClient(clientId))))
                .contains(upcoming, active, attended, completed).doesNotContain(cancelled, noShow);
    }

    // ── security ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("16 — only an admin sets a status; nobody else completes a booking that isn't theirs")
    void onlyAdminSetsStatus() {
        startsIn(-15);
        for (String token : List.of(fixtures.tokenForClient(clientId), fixtures.tokenForCoach(coachId),
                fixtures.tokenForGymManager(gymId))) {
            for (String status : List.of("CANCELLED", "NO_SHOW", "COMPLETED")) {
                assertThat(setStatus(bookingId, status, token).status()).isEqualTo(403);
            }
            assertThat(get("/api/admin/bookings", token).status()).isEqualTo(403);
        }
        scan(fixtures.tokenForCoach(coachId));

        // The client can't complete their own session.
        assertThat(complete(fixtures.tokenForClient(clientId)).status()).isIn(403, 409);
        // Nor can a coach who isn't on it (404: OwnershipGuard doesn't confirm it exists).
        Long stranger = fixtures.coach();
        assertThat(complete(fixtures.tokenForCoach(stranger)).status()).isIn(403, 404, 409);
        assertThat(adminStatus(bookingId)).isEqualTo("ATTENDED");
    }

    @Test
    @DisplayName("14 — a coach's late cancellation strikes them once, however often it is sent")
    void coachCancellationStrikesOnce() {
        String coach = fixtures.tokenForCoach(coachId);
        assertThat(patch("/api/bookings/" + bookingId + "/coach-cancel", coach, null).status()).isEqualTo(200);
        assertThat(patch("/api/bookings/" + bookingId + "/coach-cancel", coach, null).status()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT cancellation_strikes FROM coach_profiles WHERE id = ?",
                Integer.class, coachId)).isEqualTo(1);
        assertInvisibleToEveryoneButAdmin(bookingId);
    }

    @Test
    @DisplayName("a cash session cancelled before the cash came is never auto-confirmed afterwards")
    void cancelledCashIsNotAutoConfirmed() {
        Long cash = book(clientId, "CASH");
        setStatus(cash, "CANCELLED", fixtures.adminToken());
        LocalDateTime start = LocalDateTime.now().minusHours(4);
        jdbc.update("UPDATE bookings SET scheduled_start = ?, scheduled_end = ? WHERE id = ?",
                start, start.plusHours(1), cash);

        cashPaymentService.autoConfirmExpired();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments WHERE booking_id = ?", Integer.class, cash))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT payment_confirmation_status FROM bookings WHERE id = ?",
                String.class, cash)).isEqualTo("PENDING");
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** Each on its own day: a client books one pay-per-session slot per coach per day. */
    private Long book(Long client, String method) {
        Long slot = fixtures.slot(coachId, 1, DeliveryMode.IN_PERSON, LocalTime.of(10, 0));
        jdbc.update("UPDATE availability_slots SET slot_date = slot_date + ? WHERE id = ?", day++, slot);
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, "IN_PERSON", null, null, null, null, false, false, method))).id();
    }

    private void startsIn(long minutes) {
        startsIn(bookingId, minutes);
    }

    private void startsIn(Long id, long minutes) {
        LocalDateTime start = LocalDateTime.now().plusMinutes(minutes);
        jdbc.update("UPDATE bookings SET scheduled_start = ?, scheduled_end = ? WHERE id = ?",
                start, start.plusMinutes(90), id);
    }

    private void endedAgo(long minutes) {
        LocalDateTime end = LocalDateTime.now().minusMinutes(minutes);
        jdbc.update("UPDATE bookings SET scheduled_start = ?, scheduled_end = ? WHERE id = ?",
                end.minusMinutes(90), end, bookingId);
    }

    private HttpReply scan(String scannerToken) {
        return scan(bookingId, scannerToken);
    }

    /** The code the client's screen would show, scanned in the app. */
    private HttpReply scan(Long id, String scannerToken) {
        jdbc.update("UPDATE qr_credentials SET status = 'REVOKED' WHERE booking_id = ? AND status = 'ACTIVE'", id);
        String raw = inTransaction(() -> {
            Booking booking = bookingRepository.findById(id).orElseThrow();
            return credentialService.issueForBooking(booking, QrSettlementMode.RELEASE_HELD).rawToken();
        });
        return post("/api/qr/verify", scannerToken, null, "{\"token\":\"" + QrPayload.of(raw) + "\"}");
    }

    private HttpReply complete(String token) {
        return patch("/api/bookings/" + bookingId + "/complete", token, null);
    }

    private HttpReply setStatus(Long id, String status, String token) {
        return patch("/api/admin/bookings/" + id + "/status", token, "{\"status\":\"" + status + "\"}");
    }

    private int strikes() {
        return jdbc.queryForObject("SELECT no_show_strikes FROM client_profiles WHERE id = ?", Integer.class, clientId);
    }

    private JsonNode detail(Long id) {
        HttpReply reply = get("/api/admin/bookings/" + id, fixtures.adminToken());
        assertThat(reply.status()).isEqualTo(200);
        return parse(reply.body());
    }

    private String adminStatus(Long id) {
        return detail(id).path("booking").path("lifecycleStatus").asText();
    }

    private HttpReply adminList(String query) {
        return get("/api/admin/bookings" + query + (query.isEmpty() ? "?" : "&") + "size=100",
                fixtures.adminToken());
    }

    /** The booking's status in the client's or the coach's own list. */
    private String ownListStatus(String who) {
        HttpReply reply = who.equals("client")
                ? get("/api/bookings/client/" + clientId, fixtures.tokenForClient(clientId))
                : get("/api/bookings/coach/" + coachId, fixtures.tokenForCoach(coachId));
        assertThat(reply.status()).isEqualTo(200);
        for (JsonNode b : parse(reply.body())) {
            if (b.path("id").asLong() == bookingId) return b.path("lifecycleStatus").asText();
        }
        return null;
    }

    private void assertInvisibleToEveryoneButAdmin(Long id) {
        assertThat(ids(get("/api/bookings/client/" + clientId, fixtures.tokenForClient(clientId))))
                .doesNotContain(id);
        assertThat(ids(get("/api/bookings/coach/" + coachId, fixtures.tokenForCoach(coachId))))
                .doesNotContain(id);
        HttpReply gym = get("/api/bookings/coach/" + coachId, fixtures.tokenForGymManager(gymId));
        assertThat(gym.status()).isEqualTo(200);
        assertThat(ids(gym)).doesNotContain(id);
        assertThat(ids(adminList(""))).contains(id);
    }

    /** Booking ids in a list reply — a bare array, or the admin page's items. */
    private List<Long> ids(HttpReply reply) {
        assertThat(reply.status()).isEqualTo(200);
        JsonNode root = parse(reply.body());
        JsonNode items = root.isArray() ? root : root.path("items");
        List<Long> out = new ArrayList<>();
        StreamSupport.stream(items.spliterator(), false).forEach(n -> out.add(n.path("id").asLong()));
        return out;
    }

    private JsonNode parse(String body) {
        try {
            return json.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException("Not JSON: " + body, e);
        }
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
}
