package com.example.fitlink.it;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner decision 2026-09-19: when a coach is suspended, their classes are taken
 * off them until the gym assigns somebody else.
 *
 * <ul>
 *   <li>Every upcoming class they teach loses its coach and is marked as
 *       needing a new one; the places already taken are kept.</li>
 *   <li>The gym is told, per class, to assign another coach.</li>
 *   <li>A class waiting for a new coach stays in the client's class feed and
 *       the gym's public timetable, marked {@code needsNewCoach} ("coach being
 *       replaced", owner decision 2026-09-20), and takes no registrations (its
 *       waitlist stays open: {@link NeedsNewCoachWaitlistIT}; still coachless
 *       two hours before the start, it is cancelled:
 *       {@link ClassCancelledForNoCoachIT}).</li>
 *   <li>Assigning a coach puts it back. Reinstating the suspended coach does
 *       not.</li>
 * </ul>
 *
 * <p>Only classes pulled off a suspended coach are marked. A class scheduled
 * with no coach is a state the gym chose (an unstaffed class is the gym's
 * alone) and stays on sale.
 */
class CoachSuspensionUnassignsClassesIT extends IntegrationTestBase {

    @Autowired private ClassRegistrationService classRegistrationService;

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

    private void suspendCoach() {
        var reply = patch("/api/admin/users/" + userOf(coach) + "/suspend", fixtures.adminToken(),
                "{\"reason\":\"it\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    private void register(Long schedule, Long client) {
        inTransaction(() -> classRegistrationService.register(schedule, client, null, "VISA", null));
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

    private static String id(Long id) {
        return "\"id\":" + id + ",";
    }

    // ── the cascade ───────────────────────────────────────────────────────

    @Test
    @DisplayName("coach suspended: the upcoming class loses its coach, keeps its places, and the gym is told")
    void unassignsKeepsPlacesNotifiesGym() {
        Long client = fixtures.client();
        register(classId, client);
        // A class the coach already taught stays theirs: it is history.
        Long taught = fixtures.classSchedule(gym, 5);
        jdbc.update("UPDATE class_schedules SET class_date = current_date - 3 WHERE id = ?", taught);
        assign(taught, coach);

        suspendCoach();

        assertThat(jdbc.queryForObject("SELECT coach_profile_id FROM class_schedules WHERE id = ?",
                Long.class, classId)).isNull();
        assertThat(jdbc.queryForObject("SELECT coach_assignment_status FROM class_schedules WHERE id = ?",
                String.class, classId)).isNull();
        assertThat(jdbc.queryForObject("SELECT needs_new_coach FROM class_schedules WHERE id = ?",
                Boolean.class, classId)).isTrue();
        assertThat(jdbc.queryForObject("SELECT status FROM class_registrations WHERE class_schedule_id = ?",
                String.class, classId)).isEqualTo("REGISTERED");

        assertThat(jdbc.queryForObject("SELECT coach_profile_id FROM class_schedules WHERE id = ?",
                Long.class, taught)).isEqualTo(coach);
        assertThat(jdbc.queryForObject("SELECT needs_new_coach FROM class_schedules WHERE id = ?",
                Boolean.class, taught)).isFalse();

        Long manager = jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gym);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? "
                + "AND message_key = 'class.coachSuspended'", Long.class, manager)).isEqualTo(1L);
    }

    @Test
    @DisplayName("a class waiting for a new coach is listed to clients, marked, and takes no places")
    void listedMarkedUntilReassigned() {
        // Scheduled with no coach on purpose: not the suspension's business.
        Long unstaffed = fixtures.classSchedule(gym, 5);
        suspendCoach();

        String clientToken = fixtures.tokenForClient(fixtures.client());
        var feed = get("/api/classes", clientToken);
        assertThat(feed.status()).isEqualTo(200);
        assertThat(feed.body()).contains(id(classId)).contains(id(unstaffed));
        var timetable = get("/api/gyms/" + gym + "/classes", clientToken);
        assertThat(timetable.body()).contains(id(classId)).contains(id(unstaffed))
                .contains("\"needsNewCoach\":true");

        assertThatThrownBy(() -> register(classId, fixtures.client()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("new coach");

        var own = get("/api/gyms/" + gym + "/classes", fixtures.tokenForGymManager(gym));
        assertThat(own.body()).contains(id(classId)).contains("\"needsNewCoach\":true");
    }

    @Test
    @DisplayName("the gym assigns another coach: the class is listed and bookable again; reinstating the old coach reassigns nothing")
    void reassignmentRelists() {
        suspendCoach();
        // Reinstated first: that alone must not hand the class back.
        var reinstated = patch("/api/admin/users/" + userOf(coach) + "/status", fixtures.adminToken(),
                "{\"status\":\"ACTIVE\"}");
        assertThat(reinstated.status()).as(reinstated.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT coach_profile_id FROM class_schedules WHERE id = ?",
                Long.class, classId)).isNull();

        Long replacement = fixtures.coach();
        fixtures.affiliate(replacement, gym);
        var assigned = patch("/api/gyms/" + gym + "/classes/" + classId + "/assign-coach",
                fixtures.tokenForGymManager(gym), "{\"coachProfileId\":" + replacement + "}");
        assertThat(assigned.status()).as(assigned.body()).isEqualTo(200);
        assertThat(assigned.body()).contains("\"needsNewCoach\":false");

        assertThat(get("/api/classes", fixtures.tokenForClient(fixtures.client())).body()).contains(id(classId));
        Long client = fixtures.client();
        register(classId, client);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ?", Long.class, classId, client)).isEqualTo(1L);
    }
}
