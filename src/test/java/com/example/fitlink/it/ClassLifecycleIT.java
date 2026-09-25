package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.service.CashPaymentService;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrPayload;
import com.example.fitlink.qr.service.QrRateLimiter;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Class places on the booking lifecycle (owner, 2026-09-24: "the exact same
 * rules" as BookingLifecycleIT): UPCOMING → ACTIVE at the class start →
 * ATTENDED on the place's QR scan → COMPLETED only by the class's coach; admin
 * CANCELLED / NO_SHOW, hidden from the client, the coach's roster and the gym's.
 *
 * <p>One card-paid place in a class a gym's coach teaches. The clock is moved
 * by moving the class.
 */
class ClassLifecycleIT extends IntegrationTestBase {

    @Autowired private ClassRegistrationService registrationService;
    @Autowired private ClassRegistrationRepository registrationRepository;
    @Autowired private QrCredentialService credentialService;
    @Autowired private QrRateLimiter rateLimiter;
    @Autowired private CashPaymentService cashPaymentService;
    @Autowired private ObjectMapper json;

    private Long gymId;
    private Long coachId;
    private Long clientId;
    private Long classId;
    private Long regId;

    @BeforeEach
    void aClientTakesAPlace() {
        rateLimiter.clear();
        gymId = fixtures.gym();
        coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);
        clientId = fixtures.client();
        classId = taughtClass();
        regId = register(clientId, classId, "VISA");
    }

    // ── the normal lifecycle ─────────────────────────────────────────────────

    @Test
    @DisplayName("UPCOMING, ACTIVE at the start, ATTENDED on the scan, still ATTENDED after the end, COMPLETED by the coach")
    void wholeLifecycle() {
        assertThat(adminStatus(regId)).isEqualTo("UPCOMING");
        assertThat(clientListStatus()).isEqualTo("UPCOMING");

        startsIn(classId, -10);
        assertThat(adminStatus(regId)).isEqualTo("ACTIVE");
        assertThat(rosterStatus()).isEqualTo("ACTIVE");
        // Not scanned: the coach can't complete it yet.
        assertThat(complete(fixtures.tokenForCoach(coachId)).status()).isEqualTo(409);

        assertThat(scan(regId).body()).contains("\"status\":\"VALID\"");
        assertThat(adminStatus(regId)).isEqualTo("ATTENDED");

        endedAgo(classId, 120);
        assertThat(adminStatus(regId)).isEqualTo("ATTENDED");
        assertThat(clientListStatus()).isEqualTo("ATTENDED");

        assertThat(complete(fixtures.tokenForCoach(coachId)).status()).isEqualTo(204);
        assertThat(complete(fixtures.tokenForCoach(coachId)).status()).isEqualTo(204);
        assertThat(adminStatus(regId)).isEqualTo("COMPLETED");
        assertThat(clientListStatus()).isEqualTo("COMPLETED");
        assertThat(rosterStatus()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("a scan before the class starts goes straight to ATTENDED")
    void earlyScan() {
        scan(regId);
        assertThat(adminStatus(regId)).isEqualTo("ATTENDED");
    }

    // ── admin ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("admin cancels: the place goes back to the class, hidden everywhere else, money untouched, can't be scanned")
    void adminCancel() {
        int free = freePlaces();
        BigDecimal balance = fixtures.clientBalance(clientId);
        assertThat(setStatus(regId, "CANCELLED").status()).isEqualTo(200);

        assertThat(adminStatus(regId)).isEqualTo("CANCELLED");
        assertThat(freePlaces()).isEqualTo(free + 1);
        assertThat(clientListStatus()).isNull();
        assertThat(rosterStatus()).isNull();
        assertThat(jdbc.queryForObject("SELECT status || '/' || settlement_status FROM payments "
                + "WHERE class_registration_id = ?", String.class, regId)).isEqualTo("COMPLETED/HELD");
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(balance);

        startsIn(classId, -5);
        assertThat(scan(regId).body()).doesNotContain("\"status\":\"VALID\"");
        endedAgo(classId, 60);
        assertThat(adminStatus(regId)).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("admin no-show: one strike however many taps; hidden; not sendable; refunded by hand once")
    void adminNoShowAndRefund() {
        startsIn(classId, -15);
        assertThat(setStatus(regId, "NO_SHOW").status()).isEqualTo(200);
        assertThat(setStatus(regId, "NO_SHOW").status()).isEqualTo(200);
        assertThat(strikes()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM booking_status_changes WHERE class_registration_id = ?",
                Integer.class, regId)).isEqualTo(1);
        assertThat(clientListStatus()).isNull();
        assertThat(rosterStatus()).isNull();

        Long paymentId = jdbc.queryForObject("SELECT id FROM payments WHERE class_registration_id = ?",
                Long.class, regId);
        // Since 2026-09-25 a no-show place is admin's call: listed, sendable
        // as an override (PayoutOverrideIT sends one). Here admin refunds instead.
        assertThat(httpGet("/api/admin/payouts", fixtures.adminToken()).body())
                .contains("\"id\":" + paymentId + ",").contains("\"sourceStatus\":\"NO_SHOW\"");

        BigDecimal before = fixtures.clientBalance(clientId);
        String refund = "/api/admin/class-registrations/" + regId + "/refund";
        assertThat(post(refund, fixtures.adminToken(), null, "{}").status()).isEqualTo(200);
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(before.add(new BigDecimal("100.00")));
        assertThat(post(refund, fixtures.adminToken(), null, "{}").status()).isEqualTo(409);
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(before.add(new BigDecimal("100.00")));
    }

    @Test
    @DisplayName("admin toggles a place through every status and back; places and strikes stay right")
    void toggleEverything() {
        startsIn(classId, -30);
        scan(regId);
        complete(fixtures.tokenForCoach(coachId));
        int free = freePlaces();
        for (String status : List.of("CANCELLED", "NO_SHOW", "ATTENDED", "CANCELLED", "ACTIVE", "COMPLETED",
                "NO_SHOW", "UPCOMING", "ATTENDED", "COMPLETED")) {
            HttpReply reply = setStatus(regId, status);
            assertThat(reply.status()).as("-> " + status + ": " + reply.body()).isEqualTo(200);
            // Upcoming and Active are the clock's call: the class has started.
            assertThat(adminStatus(regId)).isEqualTo(status.equals("UPCOMING") ? "ACTIVE" : status);
            assertThat(strikes()).as("strikes while " + status).isEqualTo(status.equals("NO_SHOW") ? 1 : 0);
            assertThat(freePlaces()).as("free places while " + status)
                    .isEqualTo(status.equals("CANCELLED") ? free + 1 : free);
        }
        assertThat(clientListStatus()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("admin lists every class status and each filter finds its own; only admin may")
    void adminListAndSecurity() {
        Long active = register(fixtures.client(), taughtClass());
        Long cancelled = register(fixtures.client(), taughtClass());
        Long activeClass = jdbc.queryForObject("SELECT class_schedule_id FROM class_registrations WHERE id = ?",
                Long.class, active);
        startsIn(activeClass, -5);
        setStatus(cancelled, "CANCELLED");

        assertThat(ids(adminList(""))).contains(regId, active, cancelled);
        assertThat(ids(adminList("?status=UPCOMING"))).contains(regId).doesNotContain(active, cancelled);
        assertThat(ids(adminList("?status=ACTIVE"))).contains(active).doesNotContain(regId, cancelled);
        assertThat(ids(adminList("?status=CANCELLED"))).containsExactly(cancelled);

        for (String token : List.of(fixtures.tokenForClient(clientId), fixtures.tokenForCoach(coachId),
                fixtures.tokenForGymManager(gymId))) {
            assertThat(get("/api/admin/class-registrations", token).status()).isEqualTo(403);
            assertThat(patch("/api/admin/class-registrations/" + regId + "/status", token,
                    "{\"status\":\"NO_SHOW\"}").status()).isEqualTo(403);
        }
        assertThat(strikes()).isZero();
    }

    @Test
    @DisplayName("a cash place cancelled before the cash came is never auto-confirmed afterwards")
    void cancelledCashPlaceIsNotAutoConfirmed() {
        Long cashClass = taughtClass();
        Long cash = register(fixtures.client(), cashClass, "CASH");
        setStatus(cash, "CANCELLED");
        LocalDateTime start = LocalDateTime.now().minusHours(4);
        jdbc.update("UPDATE class_schedules SET class_date = ?, start_time = ?, end_time = ? WHERE id = ?",
                start.toLocalDate(), start.toLocalTime(), start.plusHours(1).toLocalTime(), cashClass);

        cashPaymentService.autoConfirmExpired();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments WHERE class_registration_id = ?",
                Integer.class, cash)).isZero();
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private Long taughtClass() {
        Long id = fixtures.classSchedule(gymId, 10);
        jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = 'ACCEPTED' "
                + "WHERE id = ?", coachId, id);
        return id;
    }

    private Long register(Long client, Long cls) {
        return register(client, cls, "VISA");
    }

    private Long register(Long client, Long cls, String method) {
        inTransaction(() -> registrationService.register(cls, client, null, method, null));
        return jdbc.queryForObject("SELECT id FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ? AND status <> 'CANCELLED'", Long.class, cls, client);
    }

    /** Moves the class so it starts {@code minutes} from now (negative: already started), 90 minutes long. */
    private void startsIn(Long cls, long minutes) {
        LocalDateTime start = LocalDateTime.now().plusMinutes(minutes);
        LocalDateTime end = start.plusMinutes(90);
        if (!end.toLocalDate().equals(start.toLocalDate())) { start = start.minusHours(3); end = start.plusMinutes(90); }
        jdbc.update("UPDATE class_schedules SET class_date = ?, start_time = ?, end_time = ? WHERE id = ?",
                start.toLocalDate(), start.toLocalTime(), end.toLocalTime(), cls);
    }

    private void endedAgo(Long cls, long minutes) {
        LocalDateTime end = LocalDateTime.now().minusMinutes(minutes);
        LocalDateTime start = end.minusMinutes(60);
        jdbc.update("UPDATE class_schedules SET class_date = ?, start_time = ?, end_time = ? WHERE id = ?",
                start.toLocalDate(), start.toLocalTime(), end.toLocalTime(), cls);
    }

    private HttpReply scan(Long reg) {
        jdbc.update("UPDATE qr_credentials SET status = 'REVOKED' WHERE class_registration_id = ? "
                + "AND status = 'ACTIVE'", reg);
        String raw = inTransaction(() -> {
            ClassRegistration r = registrationRepository.findById(reg).orElseThrow();
            return credentialService.issueForClass(r, QrSettlementMode.RELEASE_HELD).rawToken();
        });
        return post("/api/qr/verify", fixtures.tokenForGymManager(gymId), null,
                "{\"token\":\"" + QrPayload.of(raw) + "\"}");
    }

    private HttpReply complete(String token) {
        return patch("/api/classes/" + classId + "/registrations/" + clientId + "/attend", token, null);
    }

    private HttpReply setStatus(Long reg, String status) {
        return patch("/api/admin/class-registrations/" + reg + "/status", fixtures.adminToken(),
                "{\"status\":\"" + status + "\"}");
    }

    private int strikes() {
        return jdbc.queryForObject("SELECT no_show_strikes FROM client_profiles WHERE id = ?", Integer.class, clientId);
    }

    private int freePlaces() {
        return jdbc.queryForObject("SELECT available_slots FROM class_schedules WHERE id = ?", Integer.class, classId);
    }

    private String adminStatus(Long reg) {
        HttpReply reply = get("/api/admin/class-registrations/" + reg, fixtures.adminToken());
        assertThat(reply.status()).isEqualTo(200);
        return parse(reply.body()).path("booking").path("lifecycleStatus").asText();
    }

    private String clientListStatus() {
        HttpReply reply = get("/api/clients/" + clientId + "/class-registrations", fixtures.tokenForClient(clientId));
        assertThat(reply.status()).isEqualTo(200);
        for (JsonNode r : parse(reply.body())) {
            if (r.path("id").asLong() == regId) return r.path("lifecycleStatus").asText();
        }
        return null;
    }

    /** The place's status on the class roster, as its coach sees it. */
    private String rosterStatus() {
        HttpReply reply = get("/api/classes/" + classId + "/registrations", fixtures.tokenForCoach(coachId));
        assertThat(reply.status()).isEqualTo(200);
        for (JsonNode r : parse(reply.body())) {
            if (r.path("registrationId").asLong() == regId) return r.path("lifecycleStatus").asText();
        }
        return null;
    }

    private HttpReply adminList(String query) {
        return get("/api/admin/class-registrations" + query + (query.isEmpty() ? "?" : "&") + "size=100",
                fixtures.adminToken());
    }

    private List<Long> ids(HttpReply reply) {
        assertThat(reply.status()).isEqualTo(200);
        List<Long> out = new ArrayList<>();
        StreamSupport.stream(parse(reply.body()).path("items").spliterator(), false)
                .forEach(n -> out.add(n.path("id").asLong()));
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
