package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner decision 2026-09-19: the people in a class are told when its coach
 * changes.
 *
 * <p>Whenever a class's coach changes — taken off a suspended coach, a coach
 * assigned where there was none, one coach swapped for another, or the gym
 * unassigning — every client holding a REGISTERED place, and every client on
 * its waitlist (WAITING or OFFERED), gets a notification naming the old and
 * the new coach, or saying the coach is being replaced. A cancelled place and
 * a waitlist entry that is over hear nothing, and neither does anyone when the
 * "change" leaves the same coach in place.
 */
class ClassCoachChangeNotifiesClientsIT extends IntegrationTestBase {

    @Autowired private ClassRegistrationService classRegistrationService;

    private Long gym, coach, classId;

    @BeforeEach
    void classTaughtByAffiliatedCoach() {
        gym = fixtures.gym();
        coach = affiliatedCoach();
        classId = fixtures.classSchedule(gym, 2);
        jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = 'ACCEPTED' "
                + "WHERE id = ?", coach, classId);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private Long affiliatedCoach() {
        Long c = fixtures.coach();
        fixtures.affiliate(c, gym);
        return c;
    }

    private Long userOfCoach(Long coachProfile) {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coachProfile);
    }

    private Long userOfClient(Long clientProfile) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, clientProfile);
    }

    private String nameOf(Long coachProfile) {
        return jdbc.queryForObject("SELECT u.full_name FROM users u JOIN coach_profiles c ON c.user_id = u.id "
                + "WHERE c.id = ?", String.class, coachProfile);
    }

    private void register(Long client) {
        inTransaction(() -> classRegistrationService.register(classId, client, null, "VISA", null));
    }

    /** Fills the class's last place with a stranger, then puts this client on its waitlist. */
    private Long waitlisted() {
        Long client = fixtures.client();
        var joined = post("/api/waitlist/classes/" + classId, fixtures.tokenForClient(client), null, "{}");
        assertThat(joined.status()).as(joined.body()).isEqualTo(201);
        return client;
    }

    private void suspendCoach() {
        var reply = patch("/api/admin/users/" + userOfCoach(coach) + "/suspend", fixtures.adminToken(),
                "{\"reason\":\"it\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    private void assign(Long coachProfile) {
        var reply = patch("/api/gyms/" + gym + "/classes/" + classId + "/assign-coach",
                fixtures.tokenForGymManager(gym),
                "{\"coachProfileId\":" + (coachProfile == null ? "null" : coachProfile) + "}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    /** The params of every notification with this key this client got, joined. */
    private String told(Long client, String key) {
        return jdbc.queryForObject("SELECT coalesce(string_agg(params_json, '|'), '') FROM notifications "
                + "WHERE user_id = ? AND message_key = ?", String.class, userOfClient(client), key);
    }

    private long count(Long client, String key) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND message_key = ?",
                Long.class, userOfClient(client), key);
    }

    private long coachNotices(Long client) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? "
                + "AND message_key LIKE 'class.coach%'", Long.class, userOfClient(client));
    }

    // ── the four kinds of change ──────────────────────────────────────────

    @Test
    @DisplayName("coach suspended: registered and waitlisted clients are told the coach is being replaced; a cancelled place is not")
    void suspensionTellsTheClass() {
        Long registered = fixtures.client();
        Long cancelled = fixtures.client();
        register(registered);
        register(cancelled);
        inTransaction(() -> classRegistrationService.cancel(classId, cancelled));
        register(fixtures.client());
        Long waiting = waitlisted();
        Long elsewhere = fixtures.client();

        suspendCoach();

        assertThat(told(registered, "class.coachBeingReplaced")).contains(nameOf(coach));
        assertThat(told(waiting, "class.coachBeingReplaced")).contains(nameOf(coach));
        assertThat(coachNotices(cancelled)).isZero();
        assertThat(coachNotices(elsewhere)).isZero();
    }

    @Test
    @DisplayName("the gym swaps one coach for another: the class hears old and new; the same coach again says nothing")
    void reassignmentNamesBoth() {
        Long registered = fixtures.client();
        register(registered);
        register(fixtures.client());
        Long waiting = waitlisted();
        Long replacement = affiliatedCoach();

        assign(replacement);

        String params = told(registered, "class.coachReplaced");
        assertThat(params).contains(nameOf(coach)).contains(nameOf(replacement));
        assertThat(told(waiting, "class.coachReplaced")).contains(nameOf(replacement));

        assign(replacement);
        assertThat(count(registered, "class.coachReplaced")).isEqualTo(1L);
        assertThat(coachNotices(registered)).isEqualTo(1L);
    }

    @Test
    @DisplayName("a class waiting for a new coach gets one: the class is told who")
    void assignedAfterSuspension() {
        Long registered = fixtures.client();
        register(registered);
        suspendCoach();
        Long replacement = affiliatedCoach();

        assign(replacement);

        assertThat(told(registered, "class.coachAssigned")).contains(nameOf(replacement));
        assertThat(coachNotices(registered)).isEqualTo(2L);
    }

    @Test
    @DisplayName("the gym unassigns the coach: the class is told the coach is off it")
    void unassignedByTheGym() {
        Long registered = fixtures.client();
        register(registered);

        assign(null);

        assertThat(told(registered, "class.coachRemoved")).contains(nameOf(coach));
        assertThat(coachNotices(registered)).isEqualTo(1L);
    }
}
