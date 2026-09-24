package com.example.fitlink.it.security;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.pkg.dto.PackageDtos.PurchasePackageRequest;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner decision of 2026-09-19: a coach can check the profiles of the people
 * in a class they teach.
 *
 * <p>The coach teaching a class — {@code class_schedules.coach_profile_id} —
 * reaches a client whose place in it is REGISTERED or ATTENDED: the same
 * profile, health notes and progress a completed session opens. A cancelled
 * place (or a FULL attempt, which was never a place) grants nothing; neither
 * does a class the coach no longer teaches, and nobody else's class.
 *
 * <p>Narrowed by the owner later the same day: what a class gives is
 * <b>read-only</b>, and it <b>ends when the class does</b> (class_date +
 * end_time). A write keyed on the client — annotating a reading — needs a
 * completed session or a package, as before the class rule existed; the guard
 * refuses it with its usual 404. Marking the place attended is the one
 * exception, and it is the class's, not the client's: see
 * {@link ClassCoachMarksAttendanceIT}. Once the class
 * has ended it gives nothing at all, ATTENDED included, and the roster stops
 * showing the teaching coach the phone.
 *
 * <p>Clients are closed to coach inquiries unless a test says otherwise, so the
 * prospect-read rule is never what lets anybody in.
 */
class ClassCoachReachIT extends IntegrationTestBase {

    private static final AtomicInteger PHONES = new AtomicInteger();

    @Autowired private ClassRegistrationService classRegistrationService;

    /** A client with a phone number of their own; returns {id, phone}. */
    private Object[] clientWithPhone(boolean open) {
        Long client = open ? fixtures.openClient() : fixtures.client();
        String phone = String.format("0123%07d", PHONES.incrementAndGet() + (int) (System.nanoTime() % 1_000_000));
        jdbc.update("UPDATE users SET phone_number = ? "
                + "WHERE id = (SELECT user_id FROM client_profiles WHERE id = ?)", phone, client);
        return new Object[]{client, phone};
    }

    /** A class at this gym taught by this coach (null: nobody). */
    private Long classTaughtBy(Long gym, Long coach) {
        Long classId = fixtures.classSchedule(gym, 10);
        teach(classId, coach);
        return classId;
    }

    /** The gym's assign-coach, as the database sees it. */
    private void teach(Long classId, Long coach) {
        jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = ? WHERE id = ?",
                coach, coach == null ? null : "ACCEPTED", classId);
    }

    /** Moves a class to {@code hour}:00–{@code hour}:59, so one client can
     *  hold places in several without them overlapping. */
    private Long at(Long classId, int hour) {
        jdbc.update("UPDATE class_schedules SET start_time = make_time(?, 0, 0), "
                + "end_time = make_time(?, 59, 0) WHERE id = ?", hour, hour, classId);
        return classId;
    }

    private Long registerForClass(Long client, Long classId) {
        inTransaction(() -> classRegistrationService.register(classId, client, null, "VISA", null));
        return jdbc.queryForObject("SELECT id FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ?", Long.class, classId, client);
    }

    private void setStatus(Long registrationId, String status) {
        jdbc.update("UPDATE class_registrations SET status = ? WHERE id = ?", status, registrationId);
    }

    private Long affiliatedCoach(Long gym) {
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        return coach;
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

    private void assertReaches(String token, Long client) {
        assertThat(get("/api/clients/" + client, token).status()).isEqualTo(200);
        assertThat(get("/api/clients/" + client + "/health/notes", token).status()).isEqualTo(200);
        assertThat(get("/api/clients/" + client + "/health/metrics", token).status()).isEqualTo(200);
    }

    private void assertDoesNotReach(String token, Long client) {
        assertThat(get("/api/clients/" + client, token).status()).isEqualTo(404);
        assertThat(get("/api/clients/" + client + "/health/notes", token).status()).isEqualTo(404);
        assertThat(get("/api/clients/" + client + "/health/metrics", token).status()).isEqualTo(404);
    }

    @Autowired private BookingService bookingService;
    @Autowired private ClientPackageService clientPackageService;

    private HttpReply send(String method, String path, String token, String json) {
        try {
            var r = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .method(method, json == null ? java.net.http.HttpRequest.BodyPublishers.noBody()
                            : java.net.http.HttpRequest.BodyPublishers.ofString(json)).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** A reading the client logged themselves; returns its id. */
    private String metricOf(Long client) {
        // BMR needs both before a reading can be logged.
        jdbc.update("UPDATE client_profiles SET gender = 'male' WHERE id = ?", client);
        jdbc.update("UPDATE users SET date_of_birth = '1991-02-03' "
                + "WHERE id = (SELECT user_id FROM client_profiles WHERE id = ?)", client);
        var r = send("POST", "/api/clients/" + client + "/health/metrics", fixtures.tokenForClient(client),
                "{\"weightKg\":80,\"heightCm\":180}");
        assertThat(r.status()).isEqualTo(201);
        var m = java.util.regex.Pattern.compile("\"id\":(\\d+)").matcher(r.body());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    private HttpReply annotate(String metricId, Long coach) {
        return send("POST", "/api/health-metrics/" + metricId + "/annotations", fixtures.tokenForCoach(coach),
                "{\"coachProfileId\":" + coach + ",\"text\":\"watch the left knee\"}");
    }

    private HttpReply markAttended(Long classId, Long client, Long coach) {
        return send("PATCH", "/api/classes/" + classId + "/registrations/" + client + "/attend",
                fixtures.tokenForCoach(coach), null);
    }

    /** A session with this coach, run and done. */
    private void completedSession(Long client, Long coach) {
        Long slot = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(7, 0));
        Long booking = inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, "IN_PERSON", null, null, null, null, false, false, "CASH"))).id();
        jdbc.update("UPDATE bookings SET status = 'COMPLETED', scheduled_start = now() - interval '2 hour', "
                + "scheduled_end = now() - interval '1 hour' WHERE id = ?", booking);
    }

    private void boughtPackage(Long client, Long coach) {
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("900.00"));
        inTransaction(() -> clientPackageService.purchase(
                new PurchasePackageRequest(client, pkg, null, false, "VISA")));
    }

    /**
     * The class is on right now: today, from an hour ago (or midnight) to an
     * hour from now (or 23:59:59). Times come from the JVM clock the guard
     * reads, not the database's, so a server in another zone cannot skew it.
     */
    private void inProgress(Long classId) {
        LocalDateTime now = LocalDateTime.now();
        LocalTime start = now.getHour() >= 1 ? now.toLocalTime().minusHours(1) : LocalTime.MIDNIGHT;
        LocalTime end = now.getHour() < 23 ? now.toLocalTime().plusHours(1) : LocalTime.of(23, 59, 59);
        jdbc.update("UPDATE class_schedules SET class_date = ?, start_time = ?, end_time = ? WHERE id = ?",
                now.toLocalDate(), start, end, classId);
    }

    /** The class ran yesterday, 10:00-11:00: over, and inside one day. */
    private void endedYesterday(Long classId) {
        jdbc.update("UPDATE class_schedules SET class_date = ? WHERE id = ?",
                LocalDateTime.now().toLocalDate().minusDays(1), classId);
    }

    @Test
    @DisplayName("Teaching coach: a REGISTERED participant's profile opens, and the roster says so with the phone")
    void registeredParticipant() {
        Object[] c = clientWithPhone(false);
        Long client = (Long) c[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(client, classId);
        String asCoach = fixtures.tokenForCoach(coach);

        assertReaches(asCoach, client);
        var roster = get("/api/classes/" + classId + "/registrations", asCoach);
        assertThat(roster.status()).isEqualTo(200);
        assertThat(roster.body()).contains("\"clientPhoneNumber\":\"" + c[1] + "\"")
                .contains("\"clientProfileReachable\":true");
    }

    @Test
    @DisplayName("Teaching coach: a CANCELLED place or a FULL attempt grants nothing and shows no phone")
    void cancelledOrFullGrantsNothing() {
        Object[] c = clientWithPhone(false);
        Long client = (Long) c[0];
        Object[] f = clientWithPhone(false);
        Long full = (Long) f[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        setStatus(registerForClass(client, classId), "CANCELLED");
        setStatus(registerForClass(full, classId), "FULL");
        String asCoach = fixtures.tokenForCoach(coach);

        assertDoesNotReach(asCoach, client);
        assertDoesNotReach(asCoach, full);
        var roster = get("/api/classes/" + classId + "/registrations", asCoach);
        assertThat(roster.body()).doesNotContain((String) c[1]).doesNotContain((String) f[1])
                .doesNotContain("\"clientProfileReachable\":true");
    }

    @Test
    @DisplayName("Another coach — even at the same gym — reaches nobody in a class they do not teach")
    void anotherCoachGetsNothing() {
        Long client = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long colleague = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        setStatus(registerForClass(client, classId), "COMPLETED");

        assertDoesNotReach(fixtures.tokenForCoach(colleague), client);
        assertDoesNotReach(fixtures.tokenForCoach(fixtures.coach()), client);
    }

    @Test
    @DisplayName("A coach unassigned or reassigned from the class loses it; the new coach gains it")
    void unassignedOrReassignedCoachLosesIt() {
        Long client = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long replacement = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(client, classId);
        String asCoach = fixtures.tokenForCoach(coach);
        assertReaches(asCoach, client);

        teach(classId, null);
        assertDoesNotReach(asCoach, client);

        teach(classId, replacement);
        assertDoesNotReach(asCoach, client);
        assertReaches(fixtures.tokenForCoach(replacement), client);
    }

    @Test
    @DisplayName("A client of the gym who is not in the coach's class is not reached through it")
    void clientNotInTheClassGetsNothing() {
        Long inClass = (Long) clientWithPhone(false)[0];
        Long elsewhere = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(inClass, classId);
        // Same gym, a class somebody else — or nobody — teaches.
        registerForClass(elsewhere, at(classTaughtBy(gym, affiliatedCoach(gym)), 13));
        registerForClass(elsewhere, at(classTaughtBy(gym, null), 15));
        String asCoach = fixtures.tokenForCoach(coach);

        assertReaches(asCoach, inClass);
        assertDoesNotReach(asCoach, elsewhere);
    }

    @Test
    @DisplayName("Client directory: a FULL attempt at the coach's class is no purchase — the phone stays locked")
    void fullAttemptDoesNotUnlockPhone() {
        Object[] c = clientWithPhone(true);
        Long client = (Long) c[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long reg = registerForClass(client, classTaughtBy(gym, coach));
        String asCoach = fixtures.tokenForCoach(coach);
        assertThat(get("/api/clients/" + client, asCoach).body()).contains((String) c[1]);

        setStatus(reg, "FULL");
        // Open client: still a prospect the coach may read, but without the phone.
        var profile = get("/api/clients/" + client, asCoach);
        assertThat(profile.status()).isEqualTo(200);
        assertThat(profile.body()).doesNotContain((String) c[1]);
    }

    @Test
    @DisplayName("Class in progress: the teaching coach still reads, and the profile says it is read-only")
    void readsWhileTheClassIsOn() {
        Long client = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(client, classId);
        inProgress(classId);
        String asCoach = fixtures.tokenForCoach(coach);

        assertReaches(asCoach, client);
        assertThat(get("/api/clients/" + client, asCoach).body()).contains("\"readOnly\":true");
        assertThat(get("/api/classes/" + classId + "/registrations", asCoach).body())
                .contains("\"clientProfileReachable\":true");
    }

    @Test
    @DisplayName("Class only: every write keyed on the client is refused - annotating a reading, a health note")
    void classAloneGrantsNoWrite() {
        Long client = (Long) clientWithPhone(false)[0];
        String metric = metricOf(client);
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(client, classId);
        String asCoach = fixtures.tokenForCoach(coach);

        // Reading is allowed, the annotations on the reading included ...
        assertReaches(asCoach, client);
        assertThat(get("/api/health-metrics/" + metric + "/annotations", asCoach).status()).isEqualTo(200);
        // ... writing is not, with the guard's 404 rather than the service's say.
        assertThat(annotate(metric, coach).status()).isEqualTo(404);
        // Completing a place is the class's to do, not a write on the client
        // (ClassCoachMarksAttendanceIT): past the guard, and refused here
        // because the place's QR hasn't been scanned.
        assertThat(markAttended(classId, client, coach).status()).isEqualTo(409);
        // Writes under /api/clients/** were never a coach's: RoleGuard's 403.
        assertThat(send("POST", "/api/clients/" + client + "/health/notes", asCoach,
                "{\"noteType\":\"INJURY\",\"description\":\"x\"}").status()).isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT status FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ?", String.class, classId, client)).isEqualTo("REGISTERED");
    }

    @Test
    @DisplayName("Class plus a completed session: writes go through the guard; the profile is not read-only")
    void completedSessionStillWrites() {
        Long client = (Long) clientWithPhone(false)[0];
        String metric = metricOf(client);
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(client, classId);
        completedSession(client, coach);
        String asCoach = fixtures.tokenForCoach(coach);

        assertThat(get("/api/clients/" + client, asCoach).body()).contains("\"readOnly\":false");
        // Past the guard: the annotation service's own rule (an active
        // package) is what answers now, not a 404.
        assertThat(annotate(metric, coach).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("Class plus a package: annotating a reading works, as it always did")
    void packageStillWrites() {
        Long client = (Long) clientWithPhone(false)[0];
        String metric = metricOf(client);
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        registerForClass(client, classTaughtBy(gym, coach));
        boughtPackage(client, coach);

        assertThat(annotate(metric, coach).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Class over: neither a REGISTERED nor an ATTENDED place reaches the client, and the roster drops the phone")
    void nothingAfterTheClassEnds() {
        Object[] r = clientWithPhone(false);
        Object[] a = clientWithPhone(false);
        Long registered = (Long) r[0];
        Long attended = (Long) a[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        registerForClass(registered, classId);
        setStatus(registerForClass(attended, classId), "COMPLETED");
        endedYesterday(classId);
        String asCoach = fixtures.tokenForCoach(coach);

        assertDoesNotReach(asCoach, registered);
        assertDoesNotReach(asCoach, attended);
        var roster = get("/api/classes/" + classId + "/registrations", asCoach);
        assertThat(roster.status()).isEqualTo(200);
        assertThat(roster.body()).doesNotContain((String) r[1]).doesNotContain((String) a[1])
                .doesNotContain("\"clientProfileReachable\":true");
        // The gym's roster is not the coach's window: it keeps the phone.
        assertThat(get("/api/classes/" + classId + "/registrations", fixtures.tokenForGymManager(gym)).body())
                .contains((String) r[1]).contains((String) a[1]);
    }

    @Test
    @DisplayName("Class over: a completed session or a package still opens the record in full")
    void otherRelationshipsOutliveTheClass() {
        Long viaSession = (Long) clientWithPhone(false)[0];
        Long viaPackage = (Long) clientWithPhone(false)[0];
        String metric = metricOf(viaPackage);
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        setStatus(registerForClass(viaSession, classId), "COMPLETED");
        setStatus(registerForClass(viaPackage, classId), "COMPLETED");
        completedSession(viaSession, coach);
        boughtPackage(viaPackage, coach);
        endedYesterday(classId);
        String asCoach = fixtures.tokenForCoach(coach);

        assertReaches(asCoach, viaSession);
        assertReaches(asCoach, viaPackage);
        assertThat(get("/api/clients/" + viaPackage, asCoach).body()).contains("\"readOnly\":false");
        assertThat(annotate(metric, coach).status()).isEqualTo(201);
    }
}
