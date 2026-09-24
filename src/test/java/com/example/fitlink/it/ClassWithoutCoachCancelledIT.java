package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassNoCoachCancellationScheduler;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner, 2026-09-24: "if a class has no coach within 2 hours of the class, the
 * class is cancelled" — any class, not only one whose coach was suspended
 * (ClassCancelledForNoCoachIT has that case and everything the cancellation
 * does; this is about which classes it reaches).
 *
 * <p>The job is run with the moment it thinks it is, so the class stays where
 * the fixture puts it (10:00–11:00, 30 days out).
 */
class ClassWithoutCoachCancelledIT extends IntegrationTestBase {

    @Autowired private ClassRegistrationService classRegistrationService;
    @Autowired private ClassNoCoachCancellationScheduler job;

    private Long gym;
    private Long classId;
    private LocalDate day;

    @BeforeEach
    void aClassNobodyWasGiven() {
        gym = fixtures.gym();
        classId = fixtures.classSchedule(gym, 5);
        day = jdbc.queryForObject("SELECT class_date FROM class_schedules WHERE id = ?", LocalDate.class, classId);
    }

    private LocalDateTime at(int hour, int minute) {
        return day.atTime(LocalTime.of(hour, minute));
    }

    private boolean active(Long id) {
        return jdbc.queryForObject("SELECT is_active FROM class_schedules WHERE id = ?", Boolean.class, id);
    }

    private Long register(Long client) {
        inTransaction(() -> classRegistrationService.register(classId, client, null, "VISA", null));
        return jdbc.queryForObject("SELECT id FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ? AND status = 'REGISTERED'", Long.class, classId, client);
    }

    @Test
    @DisplayName("a class never given a coach is cancelled at start − 2h, like one whose coach was suspended")
    void neverStaffedIsCancelled() {
        Long client = fixtures.client();
        Long place = register(client);
        Long payment = jdbc.queryForObject("SELECT id FROM payments WHERE class_registration_id = ?",
                Long.class, place);

        job.cancelDue(at(7, 59));
        assertThat(active(classId)).as("more than two hours out").isTrue();

        job.cancelDue(at(8, 0));
        assertThat(active(classId)).isFalse();
        assertThat(jdbc.queryForObject("SELECT cancelled_no_coach_at IS NOT NULL AND needs_new_coach "
                + "FROM class_schedules WHERE id = ?", Boolean.class, classId)).isTrue();
        assertThat(jdbc.queryForObject("SELECT status || '/' || COALESCE(cancelled_by, '-') FROM class_registrations "
                + "WHERE id = ?", String.class, place)).isEqualTo("CANCELLED/SYSTEM");
        // No money moved; it waits in admin's no-coach queue and can't be sent.
        assertThat(jdbc.queryForObject("SELECT status || '/' || settlement_status FROM payments WHERE id = ?",
                String.class, payment)).isEqualTo("COMPLETED/HELD");
        assertThat(post("/api/admin/payouts/payments/" + payment + "/send", fixtures.adminToken(), null, "{}")
                .status()).isEqualTo(409);
        assertThat(get("/api/admin/classes/no-coach-cancellations").body()).contains("\"classScheduleId\":" + classId);
        // And it can never take a coach now.
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        assertThat(patch("/api/gyms/" + gym + "/classes/" + classId + "/assign-coach",
                fixtures.tokenForGymManager(gym), "{\"coachProfileId\":" + coach + "}").status()).isEqualTo(409);
    }

    @Test
    @DisplayName("a class with a coach is left alone; one given a coach in time is kept")
    void staffedIsKept() {
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        assertThat(patch("/api/gyms/" + gym + "/classes/" + classId + "/assign-coach",
                fixtures.tokenForGymManager(gym), "{\"coachProfileId\":" + coach + "}").status()).isEqualTo(200);

        job.cancelDue(at(9, 30));
        assertThat(active(classId)).isTrue();
    }

    @Test
    @DisplayName("an ended class is history — not cancelled after the fact")
    void endedIsLeftAlone() {
        job.cancelDue(at(11, 0));
        assertThat(active(classId)).isTrue();
    }

    @Test
    @DisplayName("inside the last two hours: no registrations without a coach, and the coach can't be taken off")
    void guardsInsideTheWindow() {
        // Move the class to start in an hour, today.
        LocalDateTime start = LocalDateTime.now().plusHours(1);
        org.junit.jupiter.api.Assumptions.assumeTrue(start.plusHours(1).toLocalDate().equals(start.toLocalDate()),
                "too close to midnight for a same-day class");
        jdbc.update("UPDATE class_schedules SET class_date = ?, start_time = ?, end_time = ? WHERE id = ?",
                start.toLocalDate(), start.toLocalTime(), start.plusHours(1).toLocalTime(), classId);

        var refused = post("/api/classes/" + classId + "/registrations",
                fixtures.tokenForClient(fixtures.client()), "reg-" + classId,
                "{\"paymentMethod\":\"VISA\"}");
        assertThat(refused.status()).isIn(409, 422);
        assertThat(refused.body()).contains("has no coach");

        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        String asGym = fixtures.tokenForGymManager(gym);
        assertThat(patch("/api/gyms/" + gym + "/classes/" + classId + "/assign-coach", asGym,
                "{\"coachProfileId\":" + coach + "}").status()).isEqualTo(200);
        var unassign = patch("/api/gyms/" + gym + "/classes/" + classId + "/assign-coach", asGym,
                "{\"coachProfileId\":null}");
        assertThat(unassign.status()).isEqualTo(409);
        assertThat(unassign.body()).contains("Assign another coach instead");
        assertThat(jdbc.queryForObject("SELECT coach_profile_id FROM class_schedules WHERE id = ?", Long.class, classId))
                .isEqualTo(coach);
    }

    private HttpReply get(String path) {
        try {
            var r = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder()
                            .uri(java.net.URI.create("http://localhost:" + port + path))
                            .header("Authorization", "Bearer " + fixtures.adminToken()).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
