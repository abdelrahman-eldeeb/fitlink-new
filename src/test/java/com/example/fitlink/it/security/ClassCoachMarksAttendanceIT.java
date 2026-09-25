package com.example.fitlink.it.security;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner decisions of 2026-09-19, on top of {@link ClassCoachReachIT}.
 *
 * <p><b>The coach teaching a class marks its places attended.</b> The class's
 * current coach may turn a REGISTERED place ATTENDED on
 * {@code PATCH /api/classes/{id}/registrations/{client}/attend} with no
 * session or package with the client — a class-scoped permission, not write
 * access to the client. Only from the class's start until 30 minutes after it
 * ends, when the auto-completion job marks whoever is left. The gym marks a
 * place, or the whole class, only once the class has ended, and then at any
 * time (owner, 2026-09-19). Marking moves no money and earns no points; the class's
 * QR scan stays the one thing that does, and still can afterwards.
 *
 * <p><b>A class place stops unlocking the client's phone once the class has
 * ended.</b> On the client's profile the teaching coach sees the number while
 * the class is still to come or on, and not after — registered or attended.
 * The gym's rule is unchanged: its participants keep their number.
 */
class ClassCoachMarksAttendanceIT extends IntegrationTestBase {

    private static final AtomicInteger PHONES = new AtomicInteger();

    @Autowired private ClassRegistrationService classRegistrationService;
    @Autowired private BookingService bookingService;

    // ── fixtures ─────────────────────────────────────────────────────────

    /** A client with a phone number of their own; returns {id, phone}. */
    private Object[] clientWithPhone(boolean open) {
        Long client = open ? fixtures.openClient() : fixtures.client();
        String phone = String.format("0124%07d", PHONES.incrementAndGet() + (int) (System.nanoTime() % 1_000_000));
        jdbc.update("UPDATE users SET phone_number = ? "
                + "WHERE id = (SELECT user_id FROM client_profiles WHERE id = ?)", phone, client);
        return new Object[]{client, phone};
    }

    private Long affiliatedCoach(Long gym) {
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        return coach;
    }

    /** A class at this gym taught by this coach, 30 days out, 10:00–11:00. */
    private Long classTaughtBy(Long gym, Long coach) {
        Long classId = fixtures.classSchedule(gym, 10);
        jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = 'ACCEPTED' "
                + "WHERE id = ?", coach, classId);
        return classId;
    }

    private void registerForClass(Long client, Long classId) {
        inTransaction(() -> classRegistrationService.register(classId, client, null, "VISA", null));
    }

    private String status(Long classId, Long client) {
        return jdbc.queryForObject("SELECT status FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ?", String.class, classId, client);
    }

    private void setStatus(Long classId, Long client, String status) {
        jdbc.update("UPDATE class_registrations SET status = ? WHERE class_schedule_id = ? "
                + "AND client_profile_id = ?", status, classId, client);
    }

    /** Today, from an hour ago (or midnight) to an hour from now (or 23:59:59),
     *  on the JVM clock the service reads. */
    private void inProgress(Long classId) {
        LocalDateTime now = LocalDateTime.now();
        LocalTime start = now.getHour() >= 1 ? now.toLocalTime().minusHours(1) : LocalTime.MIDNIGHT;
        LocalTime end = now.getHour() < 23 ? now.toLocalTime().plusHours(1) : LocalTime.of(23, 59, 59);
        jdbc.update("UPDATE class_schedules SET class_date = ?, start_time = ?, end_time = ? WHERE id = ?",
                now.toLocalDate(), start, end, classId);
    }

    /** Yesterday, 10:00–11:00: over, and long past any grace. */
    private void endedYesterday(Long classId) {
        jdbc.update("UPDATE class_schedules SET class_date = ? WHERE id = ?",
                LocalDateTime.now().toLocalDate().minusDays(1), classId);
    }

    /** Ended {@code minutes} ago, having run an hour; the same day, or the test is skipped. */
    private void endedMinutesAgo(Long classId, int minutes) {
        LocalDateTime end = LocalDateTime.now().minusMinutes(minutes);
        LocalDateTime start = end.minusHours(1);
        Assumptions.assumeTrue(start.toLocalDate().equals(LocalDateTime.now().toLocalDate()),
                "too close to midnight for a same-day class");
        jdbc.update("UPDATE class_schedules SET class_date = ?, start_time = ?, end_time = ? WHERE id = ?",
                start.toLocalDate(), start.toLocalTime(), end.toLocalTime(), classId);
    }

    private HttpReply attend(Long classId, Long client, String token) {
        return patch("/api/classes/" + classId + "/registrations/" + client + "/attend", token, null);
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

    /** Everything money or points on this place and its people, as one string. */
    private String ledger(Long classId, Long client, Long coach, Long gym) {
        return jdbc.queryForObject("""
                SELECT (SELECT string_agg(p.status || '/' || p.settlement_status || '/' || p.amount, ',' ORDER BY p.id)
                          FROM payments p JOIN class_registrations r ON r.id = p.class_registration_id
                         WHERE r.class_schedule_id = ? AND r.client_profile_id = ?)
                    || '|' || (SELECT r.payment_confirmation_status FROM class_registrations r
                                WHERE r.class_schedule_id = ? AND r.client_profile_id = ?)
                    || '|' || (SELECT loyalty_points || '/' || credit_balance FROM client_profiles WHERE id = ?)
                    || '|' || (SELECT credit_balance FROM coach_profiles WHERE id = ?)
                    || '|' || (SELECT credit_balance FROM gyms WHERE id = ?)
                """, String.class, classId, client, classId, client, client, coach, gym);
    }

    /** The place's QR code: still ACTIVE and never used, i.e. still scannable. */
    private String qr(Long classId, Long client) {
        return jdbc.queryForObject("""
                SELECT q.status || '/' || q.use_count FROM qr_credentials q
                  JOIN class_registrations r ON r.id = q.class_registration_id
                 WHERE r.class_schedule_id = ? AND r.client_profile_id = ?
                """, String.class, classId, client);
    }

    /** What the place's QR scan records, without the scan's own settlement. */
    private void scanned(Long classId, Long client) {
        jdbc.update("UPDATE class_registrations SET attended_at = now() WHERE class_schedule_id = ? "
                + "AND client_profile_id = ?", classId, client);
    }

    // ── completing a place (owner, 2026-09-24: the session rules) ────────

    @Test
    @DisplayName("Teaching coach completes a place only after its QR was scanned, and nothing moves")
    void teachingCoachCompletesAfterScan() {
        Long client = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(client, classId);
        inProgress(classId);
        String asCoach = fixtures.tokenForCoach(coach);

        // Active, not scanned: refused, and says why.
        HttpReply notYet = attend(classId, client, asCoach);
        assertThat(notYet.status()).isEqualTo(409);
        assertThat(notYet.body()).contains("hasn't been scanned");
        assertThat(status(classId, client)).isEqualTo("REGISTERED");

        scanned(classId, client);
        String before = ledger(classId, client, coach, gym);
        assertThat(before).contains("HELD");

        assertThat(attend(classId, client, asCoach).status()).isEqualTo(204);
        assertThat(status(classId, client)).isEqualTo("COMPLETED");
        // Completing moves no money and earns no points: the scan does those.
        assertThat(ledger(classId, client, coach, gym)).isEqualTo(before);
        // Still a class-scoped permission: the client's record stays read-only.
        assertThat(get("/api/clients/" + client, asCoach).body()).contains("\"readOnly\":true");
        // A second press changes nothing.
        assertThat(attend(classId, client, asCoach).status()).isEqualTo(204);
        assertThat(status(classId, client)).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("A coach who does not teach the class cannot mark it — a colleague, a stranger, nor one with a completed session")
    void anotherCoachCannot() {
        Long client = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long colleague = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(client, classId);
        inProgress(classId);
        // The colleague has run a session with this client: write access to
        // the client is not the same as running this class.
        Long slot = fixtures.slot(colleague, 1, DeliveryMode.IN_PERSON, LocalTime.of(7, 0));
        Long booking = inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, "IN_PERSON", null, null, null, null, false, false, "VISA"))).id();
        jdbc.update("UPDATE bookings SET status = 'COMPLETED', scheduled_start = now() - interval '2 day', "
                + "scheduled_end = now() - interval '2 day' + interval '1 hour' WHERE id = ?", booking);

        assertThat(attend(classId, client, fixtures.tokenForCoach(colleague)).status()).isEqualTo(404);
        assertThat(attend(classId, client, fixtures.tokenForCoach(fixtures.coach())).status()).isEqualTo(404);
        // Unassigned from the class: no longer its coach.
        jdbc.update("UPDATE class_schedules SET coach_profile_id = NULL, coach_assignment_status = NULL "
                + "WHERE id = ?", classId);
        assertThat(attend(classId, client, fixtures.tokenForCoach(coach)).status()).isEqualTo(404);
        assertThat(status(classId, client)).isEqualTo("REGISTERED");
    }

    @Test
    @DisplayName("The gym completes places only for a class with no coach — attended ones, one at a time or all")
    void gymOnlyForAClassWithoutACoach() {
        Long one = (Long) clientWithPhone(false)[0];
        Long rest = (Long) clientWithPhone(false)[0];
        Long unscanned = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(one, classId);
        registerForClass(rest, classId);
        registerForClass(unscanned, classId);
        endedYesterday(classId);
        scanned(classId, one);
        scanned(classId, rest);
        String asGym = fixtures.tokenForGymManager(gym);
        String bulk = "/api/gyms/" + gym + "/classes/" + classId + "/complete";

        // The class has a coach: completing is theirs.
        HttpReply refused = attend(classId, one, asGym);
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body()).contains("coach marks");
        assertThat(patch(bulk, asGym, null).status()).isEqualTo(409);

        // No coach: the gym does it.
        jdbc.update("UPDATE class_schedules SET coach_profile_id = NULL, coach_assignment_status = NULL "
                + "WHERE id = ?", classId);
        assertThat(attend(classId, one, asGym).status()).isEqualTo(204);
        assertThat(status(classId, one)).isEqualTo("COMPLETED");
        assertThat(patch(bulk, asGym, null).status()).isEqualTo(204);
        assertThat(status(classId, rest)).isEqualTo("COMPLETED");
        // Never scanned: the bulk action leaves it, one at a time refuses it.
        assertThat(status(classId, unscanned)).isEqualTo("REGISTERED");
        assertThat(attend(classId, unscanned, asGym).status()).isEqualTo(409);
        // Another gym's manager gets nowhere.
        assertThat(attend(classId, one, fixtures.tokenForGymManager(fixtures.gym())).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("A client can't complete a place — their own or anyone's")
    void clientCannotComplete() {
        Long client = (Long) clientWithPhone(false)[0];
        Long other = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long classId = classTaughtBy(gym, affiliatedCoach(gym));
        registerForClass(client, classId);
        registerForClass(other, classId);
        scanned(classId, client);

        assertThat(attend(classId, other, fixtures.tokenForClient(client)).status()).isIn(404, 409);
        assertThat(attend(classId, client, fixtures.tokenForClient(client)).status()).isEqualTo(409);
        assertThat(status(classId, client)).isEqualTo("REGISTERED");
        assertThat(status(classId, other)).isEqualTo("REGISTERED");
    }

    @Test
    @DisplayName("No time window: the scan is what matters — before the start, or long after the end")
    void noWindowJustTheScan() {
        Long early = (Long) clientWithPhone(false)[0];
        Long late = (Long) clientWithPhone(false)[0];
        Long lateUnscanned = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        String asCoach = fixtures.tokenForCoach(coach);

        Long future = classTaughtBy(gym, coach);
        registerForClass(early, future);
        scanned(future, early);
        assertThat(attend(future, early, asCoach).status()).isEqualTo(204);
        assertThat(status(future, early)).isEqualTo("COMPLETED");

        Long yesterday = classTaughtBy(gym, coach);
        registerForClass(late, yesterday);
        registerForClass(lateUnscanned, yesterday);
        endedYesterday(yesterday);
        scanned(yesterday, late);
        assertThat(attend(yesterday, late, asCoach).status()).isEqualTo(204);
        assertThat(status(yesterday, late)).isEqualTo("COMPLETED");
        // The end time completed nothing, and without a scan the coach can't.
        assertThat(status(yesterday, lateUnscanned)).isEqualTo("REGISTERED");
        assertThat(attend(yesterday, lateUnscanned, asCoach).status()).isEqualTo(409);
    }

    // ── the phone on the client's profile ────────────────────────────────

    @Test
    @DisplayName("Class-only coach: the profile phone shows while the class is to come or on, and not once it has ended")
    void phoneOnlyUntilTheClassEnds() {
        Object[] r = clientWithPhone(true);
        Object[] a = clientWithPhone(true);
        Long registered = (Long) r[0];
        Long attended = (Long) a[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(registered, classId);
        registerForClass(attended, classId);
        setStatus(classId, attended, "COMPLETED");
        String asCoach = fixtures.tokenForCoach(coach);

        // To come.
        assertThat(get("/api/clients/" + registered, asCoach).body()).contains((String) r[1]);
        // On.
        inProgress(classId);
        assertThat(get("/api/clients/" + registered, asCoach).body()).contains((String) r[1]);
        assertThat(get("/api/clients/" + attended, asCoach).body()).contains((String) a[1]);

        // Over. Both clients are open to coach inquiries, so the profile still
        // reads as a prospect — the number is what goes.
        endedYesterday(classId);
        var afterRegistered = get("/api/clients/" + registered, asCoach);
        var afterAttended = get("/api/clients/" + attended, asCoach);
        assertThat(afterRegistered.status()).isEqualTo(200);
        assertThat(afterAttended.status()).isEqualTo(200);
        assertThat(afterRegistered.body()).doesNotContain((String) r[1]);
        assertThat(afterAttended.body()).doesNotContain((String) a[1]);

        // The gym's own rule is not the coach's: its participant keeps the number.
        assertThat(get("/api/clients/" + attended, fixtures.tokenForGymManager(gym)).body())
                .contains((String) a[1]);
    }
}
