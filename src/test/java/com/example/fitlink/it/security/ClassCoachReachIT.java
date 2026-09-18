package com.example.fitlink.it.security;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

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
 * does a class the coach no longer teaches, and nobody else's class. An
 * attended class keeps granting after it has run, as a completed session does.
 * The roster shows the phone to the teaching coach on the same terms.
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
    @DisplayName("Teaching coach: an ATTENDED participant stays reachable after the class has run")
    void attendedParticipantOfAPastClass() {
        Long client = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long coach = affiliatedCoach(gym);
        Long classId = classTaughtBy(gym, coach);
        setStatus(registerForClass(client, classId), "ATTENDED");
        // Yesterday, 10:00–11:00: inside one day whatever the time of the run.
        jdbc.update("UPDATE class_schedules SET class_date = current_date - 1 WHERE id = ?", classId);

        assertReaches(fixtures.tokenForCoach(coach), client);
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
        setStatus(registerForClass(client, classId), "ATTENDED");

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
}
