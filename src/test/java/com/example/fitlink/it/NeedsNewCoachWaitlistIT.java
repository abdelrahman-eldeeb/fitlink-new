package com.example.fitlink.it;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner decision 2026-09-19, on top of {@link CoachSuspensionUnassignsClassesIT}:
 * a class waiting for a new coach (needs_new_coach) is a waitlist, not a dead end.
 *
 * <ul>
 *   <li>Until it has finished, a client can join its waitlist — whether or not
 *       it has free places — but still cannot register.</li>
 *   <li>Nobody on that waitlist is offered a place while it has no coach: an
 *       offer they could not take would just expire on them.</li>
 *   <li>Once the gym assigns a coach, every waiting client is offered a free
 *       place (the ordinary waitlist offer), and can take it.</li>
 *   <li>Once it has finished, it is not found for anyone who did not hold a
 *       place in it. The gym and admin still see it.</li>
 * </ul>
 */
class NeedsNewCoachWaitlistIT extends IntegrationTestBase {

    @Autowired private ClassRegistrationService classRegistrationService;

    private Long gym, coach, classId;

    @BeforeEach
    void classWaitingForANewCoach() {
        gym = fixtures.gym();
        coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        classId = fixtures.classSchedule(gym, 3);
        jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = 'ACCEPTED' "
                + "WHERE id = ?", coach, classId);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private void suspendCoach() {
        Long user = jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
        var reply = patch("/api/admin/users/" + user + "/suspend", fixtures.adminToken(), "{\"reason\":\"it\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT needs_new_coach FROM class_schedules WHERE id = ?",
                Boolean.class, classId)).isTrue();
    }

    private void register(Long client) {
        inTransaction(() -> classRegistrationService.register(classId, client, null, "VISA", null));
    }

    private HttpReply joinWaitlist(Long client) {
        return post("/api/waitlist/classes/" + classId, fixtures.tokenForClient(client), null, "{}");
    }

    private String entryStatus(Long client) {
        return jdbc.queryForObject("SELECT status FROM waitlist_entries WHERE class_schedule_id = ? "
                + "AND client_profile_id = ? ORDER BY id DESC LIMIT 1", String.class, classId, client);
    }

    private Long entryId(Long client) {
        return jdbc.queryForObject("SELECT id FROM waitlist_entries WHERE class_schedule_id = ? "
                + "AND client_profile_id = ? ORDER BY id DESC LIMIT 1", Long.class, classId, client);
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

    // ── before it finishes ────────────────────────────────────────────────

    @Test
    @DisplayName("waiting for a coach, with places free: a client joins the waitlist but cannot register; the class page says so")
    void waitlistOpenRegistrationClosed() {
        suspendCoach();
        Long client = fixtures.client();

        var joined = joinWaitlist(client);
        assertThat(joined.status()).as(joined.body()).isEqualTo(201);
        assertThat(entryStatus(client)).isEqualTo("WAITING");
        assertThat(joinWaitlist(client).status()).as("once is enough").isEqualTo(409);

        assertThatThrownBy(() -> register(fixtures.client()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("new coach");

        var page = get("/api/classes/" + classId, fixtures.tokenForClient(client));
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.body()).contains("\"needsNewCoach\":true");
    }

    @Test
    @DisplayName("a client already holding a place is not also put on the waitlist")
    void placeHolderNotWaitlisted() {
        Long client = fixtures.client();
        register(client);
        suspendCoach();
        assertThat(joinWaitlist(client).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("a place freed while there is no coach offers nobody anything; assigning a coach offers it, and it can be taken")
    void offeredOnceStaffed() {
        Long leaving = fixtures.client();
        register(leaving);
        suspendCoach();
        Long waiting = fixtures.client();
        assertThat(joinWaitlist(waiting).status()).isEqualTo(201);

        inTransaction(() -> classRegistrationService.cancel(classId, leaving));
        assertThat(entryStatus(waiting)).as("no coach, no offer").isEqualTo("WAITING");

        Long replacement = fixtures.coach();
        fixtures.affiliate(replacement, gym);
        var assigned = patch("/api/gyms/" + gym + "/classes/" + classId + "/assign-coach",
                fixtures.tokenForGymManager(gym), "{\"coachProfileId\":" + replacement + "}");
        assertThat(assigned.status()).as(assigned.body()).isEqualTo(200);
        assertThat(entryStatus(waiting)).isEqualTo("OFFERED");

        var confirmed = post("/api/waitlist/" + entryId(waiting) + "/confirm-class",
                fixtures.tokenForClient(waiting), null, "{\"paymentMethod\":\"CASH\"}");
        assertThat(confirmed.status()).as(confirmed.body()).isEqualTo(201);
        assertThat(entryStatus(waiting)).isEqualTo("CONFIRMED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ? AND status = 'REGISTERED'", Long.class, classId, waiting)).isEqualTo(1L);
    }

    // ── once it has finished ──────────────────────────────────────────────

    @Test
    @DisplayName("finished while still waiting for a coach: not found for outsiders, found for its own clients, the gym and admin")
    void finishedIsNotFoundForOutsiders() {
        Long holder = fixtures.client();
        register(holder);
        suspendCoach();
        jdbc.update("UPDATE class_schedules SET class_date = ? WHERE id = ?", LocalDate.now().minusDays(1), classId);

        Long outsider = fixtures.client();
        assertThat(get("/api/classes/" + classId, fixtures.tokenForClient(outsider)).status()).isEqualTo(404);
        assertThat(joinWaitlist(outsider).status()).isEqualTo(404);

        assertThat(get("/api/classes/" + classId, fixtures.tokenForClient(holder)).status()).isEqualTo(200);
        assertThat(get("/api/classes/" + classId, fixtures.tokenForGymManager(gym)).status()).isEqualTo(200);
        assertThat(get("/api/classes/" + classId, fixtures.adminToken()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("a finished class that has a coach is untouched by this rule")
    void finishedStaffedClassStillFound() {
        jdbc.update("UPDATE class_schedules SET class_date = ? WHERE id = ?", LocalDate.now().minusDays(1), classId);
        assertThat(get("/api/classes/" + classId, fixtures.tokenForClient(fixtures.client())).status())
                .isEqualTo(200);
    }
}
