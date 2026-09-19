package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.user.service.SuspensionExpiryScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner decision 2026-09-20: <b>once reinstated, everything goes back to
 * normal</b> — for a coach, the classes their suspension took off them.
 *
 * <ul>
 *   <li>A class still waiting for a new coach because of <em>this</em> coach's
 *       suspension goes back to them: coach set, flag cleared, back on sale.
 *       Its clients hear who teaches it, the gym and the coach are told.</li>
 *   <li>Not when the gym has moved on: a class it already reassigned stays
 *       reassigned, and neither a class that is no longer running (deactivated,
 *       cancelled, already started) nor a class at a gym the coach has left is
 *       handed back.</li>
 *   <li>Both ways a suspension ends do the same, and it holds any number of
 *       times.</li>
 * </ul>
 */
class CoachReinstatementRestoresClassesIT extends IntegrationTestBase {

    enum Lift { ADMIN, EXPIRY }

    @Autowired private ClassRegistrationService classRegistrationService;
    @Autowired private SuspensionExpiryScheduler suspensionExpiryScheduler;

    private Long gym, coach, classId;

    @BeforeEach
    void classTaughtByAffiliatedCoach() {
        gym = fixtures.gym();
        coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        classId = fixtures.classSchedule(gym, 5);
        assign(classId, coach);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private void assign(Long schedule, Long coachProfile) {
        jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = 'ACCEPTED' "
                + "WHERE id = ?", coachProfile, schedule);
    }

    private Long userOf(Long coachProfile) {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coachProfile);
    }

    private Long manager() {
        return jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gym);
    }

    private void suspend(Long coachProfile) {
        var reply = patch("/api/admin/users/" + userOf(coachProfile) + "/suspend", fixtures.adminToken(),
                "{\"reason\":\"it\",\"durationDays\":1}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    private void reinstate(Long coachProfile, Lift lift) {
        if (lift == Lift.ADMIN) {
            var reply = patch("/api/admin/users/" + userOf(coachProfile) + "/status", fixtures.adminToken(),
                    "{\"status\":\"ACTIVE\"}");
            assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        } else {
            jdbc.update("UPDATE users SET suspended_until = now() - interval '1 minute' WHERE id = ?",
                    userOf(coachProfile));
            suspensionExpiryScheduler.reactivateExpiredSuspensions();
        }
        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userOf(coachProfile)))
                .isEqualTo("ACTIVE");
    }

    private Long coachOf(Long schedule) {
        return jdbc.queryForObject("SELECT coach_profile_id FROM class_schedules WHERE id = ?", Long.class, schedule);
    }

    private boolean waiting(Long schedule) {
        return jdbc.queryForObject("SELECT needs_new_coach FROM class_schedules WHERE id = ?", Boolean.class, schedule);
    }

    private long notices(Long user, String key) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND message_key = ?",
                Long.class, user, key);
    }

    private Long clientUser(Long clientProfile) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, clientProfile);
    }

    private void register(Long schedule, Long client) {
        inTransaction(() -> classRegistrationService.register(schedule, client, null, "VISA", null));
    }

    // ── restore ───────────────────────────────────────────────────────────

    @ParameterizedTest(name = "{0}")
    @EnumSource(Lift.class)
    @DisplayName("reinstated: the class goes back to the coach and on sale; its clients, the gym and the coach are told")
    void classGoesBack(Lift lift) {
        Long client = fixtures.client();
        register(classId, client);
        suspend(coach);
        assertThat(coachOf(classId)).isNull();

        reinstate(coach, lift);

        assertThat(coachOf(classId)).isEqualTo(coach);
        assertThat(jdbc.queryForObject("SELECT coach_assignment_status FROM class_schedules WHERE id = ?",
                String.class, classId)).isEqualTo("ACCEPTED");
        assertThat(waiting(classId)).isFalse();
        assertThat(jdbc.queryForObject("SELECT status FROM class_registrations WHERE class_schedule_id = ?",
                String.class, classId)).isEqualTo("REGISTERED");

        assertThat(notices(clientUser(client), "class.coachAssigned")).isEqualTo(1L);
        assertThat(notices(manager(), "class.coachReinstated")).isEqualTo(1L);
        assertThat(notices(userOf(coach), "class.returnedAfterReinstatement")).isEqualTo(1L);

        // On sale again: a new client can take a place.
        Long newcomer = fixtures.client();
        register(classId, newcomer);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ?", Long.class, classId, newcomer)).isEqualTo(1L);
    }

    @Test
    @DisplayName("a class the gym already reassigned stays with the new coach")
    void reassignedStaysReassigned() {
        suspend(coach);
        Long replacement = fixtures.coach();
        fixtures.affiliate(replacement, gym);
        var assigned = patch("/api/gyms/" + gym + "/classes/" + classId + "/assign-coach",
                fixtures.tokenForGymManager(gym), "{\"coachProfileId\":" + replacement + "}");
        assertThat(assigned.status()).as(assigned.body()).isEqualTo(200);

        reinstate(coach, Lift.ADMIN);

        assertThat(coachOf(classId)).isEqualTo(replacement);
        assertThat(notices(manager(), "class.coachReinstated")).isZero();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Lift.class)
    @DisplayName("not handed back: a deactivated class, a class already started, a class at a gym the coach left, another coach's class")
    void notHandedBack(Lift lift) {
        Long deactivated = fixtures.classSchedule(gym, 5);
        assign(deactivated, coach);
        Long started = fixtures.classSchedule(gym, 5);
        assign(started, coach);
        Long otherGym = fixtures.gym();
        Long otherGymClass = fixtures.classSchedule(otherGym, 5);
        Long other = fixtures.coach();
        fixtures.affiliate(other, gym);
        Long othersClass = fixtures.classSchedule(gym, 5);
        assign(othersClass, other);

        suspend(coach);
        suspend(other);
        // After the suspension: the gym (or a job) cancels one, one starts.
        jdbc.update("UPDATE class_schedules SET is_active = false WHERE id = ?", deactivated);
        jdbc.update("UPDATE class_schedules SET class_date = current_date - 1 WHERE id = ?", started);

        reinstate(coach, lift);

        assertThat(coachOf(deactivated)).isNull();
        assertThat(coachOf(started)).isNull();
        assertThat(coachOf(othersClass)).isNull();
        assertThat(waiting(othersClass)).isTrue();
        // The main class does go back — the others are not skipped for it.
        assertThat(coachOf(classId)).isEqualTo(coach);
        assertThat(coachOf(otherGymClass)).isNull();
    }

    @Test
    @DisplayName("a coach who left the gym while suspended does not get its classes back; they keep waiting for a new coach")
    void coachWhoLeftTheGym() {
        suspend(coach);
        jdbc.update("UPDATE coach_profiles SET affiliated_gym_id = NULL, is_independent = true WHERE id = ?", coach);

        reinstate(coach, Lift.EXPIRY);

        assertThat(coachOf(classId)).isNull();
        assertThat(waiting(classId)).isTrue();

        // Decided once: rejoining and a later suspension/reinstatement do not
        // hand this class back (it was never theirs again).
        fixtures.affiliate(coach, gym);
        suspend(coach);
        reinstate(coach, Lift.ADMIN);
        assertThat(coachOf(classId)).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Lift.class)
    @DisplayName("idempotent: reinstating twice returns it once; a second suspension takes it and a second reinstatement returns it")
    void idempotent(Lift lift) {
        suspend(coach);
        reinstate(coach, lift);
        var again = patch("/api/admin/users/" + userOf(coach) + "/status", fixtures.adminToken(),
                "{\"status\":\"ACTIVE\"}");
        assertThat(again.status()).as(again.body()).isEqualTo(200);
        suspensionExpiryScheduler.reactivateExpiredSuspensions();
        assertThat(notices(manager(), "class.coachReinstated")).isEqualTo(1L);

        suspend(coach);
        assertThat(coachOf(classId)).isNull();
        assertThat(waiting(classId)).isTrue();

        reinstate(coach, lift);
        assertThat(coachOf(classId)).isEqualTo(coach);
        assertThat(waiting(classId)).isFalse();
        assertThat(notices(manager(), "class.coachReinstated")).isEqualTo(2L);
    }
}
