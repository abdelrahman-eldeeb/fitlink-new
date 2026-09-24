package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner rule, 2026-09-19: a class the client has already attended is not
 * offered to them again. The server already refuses the registration
 * (ClassReRegistrationIT); this is the half the app needs to not offer it —
 * {@code attendedByMe} on every class the signed-in client reads, whether in
 * the feed, a gym's timetable or the class itself.
 *
 * <p>Asked once per page, not once per class (ListQueryCountIT's rule).
 */
class AttendedClassFlagIT extends IntegrationTestBase {

    @Autowired private ClassRegistrationService classRegistrationService;
    @Autowired private EntityManagerFactory entityManagerFactory;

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

    private void attend(Long classId, Long client) {
        inTransaction(() -> classRegistrationService.register(classId, client, null, "VISA", null));
        jdbc.update("UPDATE class_registrations SET status = 'COMPLETED' "
                + "WHERE class_schedule_id = ? AND client_profile_id = ?", classId, client);
    }

    /** The flag on this class's object in a JSON list or object. */
    private static Boolean flagFor(String json, Long classId) {
        var m = java.util.regex.Pattern.compile("\\{\"id\":" + classId + ",[^{}]*?\"attendedByMe\":(true|false)")
                .matcher(json);
        assertThat(m.find()).as("class " + classId + " in " + json).isTrue();
        return Boolean.valueOf(m.group(1));
    }

    @Test
    @DisplayName("a class the client attended says so, in the feed, the gym's timetable and on its own; only to that client")
    void attendedClassIsFlagged() {
        Long gym = fixtures.gym();
        Long attended = fixtures.classSchedule(gym, 5);
        Long registered = fixtures.classSchedule(gym, 5);
        Long untouched = fixtures.classSchedule(gym, 5);
        // Different days, so the two places do not overlap.
        jdbc.update("UPDATE class_schedules SET class_date = class_date + 1 WHERE id = ?", registered);
        jdbc.update("UPDATE class_schedules SET class_date = class_date + 2 WHERE id = ?", untouched);
        Long client = fixtures.client();
        attend(attended, client);
        inTransaction(() -> classRegistrationService.register(registered, client, null, "VISA", null));
        String me = fixtures.tokenForClient(client);

        for (String path : new String[] {"/api/classes?limit=50", "/api/gyms/" + gym + "/classes"}) {
            var reply = get(path, me);
            assertThat(reply.status()).as(reply.body()).isEqualTo(200);
            assertThat(flagFor(reply.body(), attended)).as(path).isTrue();
            assertThat(flagFor(reply.body(), registered)).as(path).isFalse();
            assertThat(flagFor(reply.body(), untouched)).as(path).isFalse();
        }
        assertThat(flagFor(get("/api/classes/" + attended, me).body(), attended)).isTrue();
        assertThat(flagFor(get("/api/classes/" + untouched, me).body(), untouched)).isFalse();

        // Someone else's attendance is not theirs.
        String other = fixtures.tokenForClient(fixtures.client());
        assertThat(flagFor(get("/api/classes/" + attended, other).body(), attended)).isFalse();
        assertThat(flagFor(get("/api/gyms/" + gym + "/classes", fixtures.tokenForGymManager(gym)).body(), attended))
                .isFalse();
    }

    @Test
    @DisplayName("the flag costs one query per page, however many classes the feed holds")
    void flagDoesNotScaleWithRows() {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        Long gym = fixtures.gym();
        Long client = fixtures.client();
        String me = fixtures.tokenForClient(client);
        for (int i = 0; i < 3; i++) {
            Long c = fixtures.classSchedule(gym, 5);
            jdbc.update("UPDATE class_schedules SET class_date = class_date + ? WHERE id = ?", i, c);
            attend(c, client);
        }
        String path = "/api/gyms/" + gym + "/classes";

        long before = statistics.getPrepareStatementCount();
        assertThat(get(path, me).status()).isEqualTo(200);
        long few = statistics.getPrepareStatementCount() - before;

        for (int i = 3; i < 15; i++) {
            Long c = fixtures.classSchedule(gym, 5);
            jdbc.update("UPDATE class_schedules SET class_date = class_date + ? WHERE id = ?", i, c);
            attend(c, client);
        }
        before = statistics.getPrepareStatementCount();
        var many = get(path, me);
        long manyCount = statistics.getPrepareStatementCount() - before;

        assertThat(many.body().split("\"attendedByMe\":true", -1).length - 1).isEqualTo(15);
        assertThat(few).isPositive();
        assertThat(manyCount - few).as("3 classes cost %d queries and 15 cost %d", few, manyCount)
                .isLessThanOrEqualTo(3);
    }
}
