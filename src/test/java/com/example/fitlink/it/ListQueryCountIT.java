package com.example.fitlink.it;

import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.SettlementStatus;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A list endpoint must not issue more queries because it returned more rows.
 *
 * <h2>The defect (HANDOFF §0.2b C)</h2>
 * {@code BookingServiceImpl.toResponse} walks the booking's client, that
 * client's user, the coach, the coach's affiliated gym, the availability slot,
 * the client package and the client membership — all lazy, all per row. The
 * whole application contained three {@code JOIN FETCH}es and no batch size, so
 * listing N bookings cost one query for the list and several more for every
 * single row. §6y's page cap of 200 bounded that at roughly 800 queries a
 * request; bounding a bad query is not fixing it.
 *
 * <h2>What this test asserts, and why it is a delta</h2>
 * Not "a list costs at most K queries" — K depends on how many associations the
 * mapper happens to touch today, so that test would fail every time somebody
 * adds a field, which teaches people to raise the number rather than look. It
 * asserts the property that actually matters and that the fix actually
 * provides: <em>the query count does not grow with the row count</em>. Four
 * times the rows, and the same number of queries, because
 * {@code hibernate.default_batch_fetch_size} resolves the whole page's proxies
 * in one {@code WHERE id IN (…)} per association instead of one per row.
 *
 * <p>Every row here is a different client — {@code paidSessionFor} mints one
 * per session — so the client and user associations are genuinely distinct and
 * cannot pass by first-level cache hits. The coach is shared, which is the
 * realistic shape of a coach's own list.
 *
 * <p><b>Verified able to fail.</b> Removing
 * {@code spring.jpa.properties.hibernate.default_batch_fetch_size} from
 * {@code application.properties} makes both cases below fail, and the numbers
 * they print are the ones quoted in the commit message.
 */
class ListQueryCountIT extends IntegrationTestBase {

    /** Small enough to be quick, large enough that N+1 is unmistakable. */
    private static final int FEW = 5;
    private static final int MANY = 20;

    /**
     * Batching turns per-row queries into per-page ones, but not into zero
     * extra queries — one page still costs one round trip per association, and
     * a lazy proxy that happens to resolve on its own adds another. A couple of
     * queries of slack keeps this about growth rather than about the exact
     * shape of the mapper.
     */
    private static final long SLACK = 3;

    @Autowired private BookingService bookingService;
    @Autowired private com.example.fitlink.schedule.service.ClassRegistrationService classRegistrationService;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Statistics statistics;

    @BeforeEach
    void enableStatistics() {
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
    }

    @Test
    @DisplayName("four times the bookings does not mean four times the queries")
    void listDoesNotScaleWithRows() {
        Long coachId = fixtures.coach();

        seed(coachId, FEW, 0);
        long few = countQueries(() -> bookingService.listForCoach(
                coachId, PageRequest.of(0, 200)));

        seed(coachId, MANY - FEW, FEW);
        long many = countQueries(() -> bookingService.listForCoach(
                coachId, PageRequest.of(0, 200)));

        assertThat(many - few)
                .as("%d rows cost %d queries and %d rows cost %d — the difference is "
                        + "the N+1", FEW, few, MANY, many)
                .isLessThanOrEqualTo(SLACK);
    }

    /**
     * The same, signed in as the coach — the way the app calls it. Each row now
     * says whether its client's profile will open for the caller
     * (ClientContact), and that has to be asked once per page, not once per
     * row: every seeded session is a different client, so a per-row check
     * would show up here as the whole difference.
     */
    @Test
    @DisplayName("the per-row 'can I open this client' flag is asked once per page")
    void reachabilityDoesNotScaleWithRows() {
        Long coachId = fixtures.coach();
        Long coachUserId = jdbc.queryForObject(
                "SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coachId);
        var me = new com.example.fitlink.auth.model.AuthenticatedUser(
                coachUserId, "coach@example.test", com.example.fitlink.user.model.UserRole.COACH, null);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        me, null, java.util.List.of()));
        try {
            seed(coachId, FEW, 0);
            long few = countQueries(() -> bookingService.listForCoach(coachId, PageRequest.of(0, 200)));

            seed(coachId, MANY - FEW, FEW);
            long many = countQueries(() -> bookingService.listForCoach(coachId, PageRequest.of(0, 200)));

            assertThat(many - few)
                    .as("%d rows cost %d queries and %d rows cost %d", FEW, few, MANY, many)
                    .isLessThanOrEqualTo(SLACK);
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    /**
     * The teaching coach's class roster, over HTTP the way the app reads it.
     * Each row's flag now also asks whether the client is in a class the
     * caller teaches (owner, 2026-09-19) — one more query per page, never one
     * per registrant.
     */
    @Test
    @DisplayName("a class roster's 'can I open this client' flag is asked once per page")
    void rosterReachabilityDoesNotScaleWithRows() {
        Long gym = fixtures.gym();
        Long coachId = fixtures.coach();
        fixtures.affiliate(coachId, gym);
        Long classId = fixtures.classSchedule(gym, MANY);
        jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = 'ACCEPTED' "
                + "WHERE id = ?", coachId, classId);
        String token = fixtures.tokenForCoach(coachId);

        register(classId, FEW);
        long few = countQueries(() -> assertThat(getStatus("/api/classes/" + classId + "/registrations", token))
                .isEqualTo(200));

        register(classId, MANY - FEW);
        long many = countQueries(() -> assertThat(getStatus("/api/classes/" + classId + "/registrations", token))
                .isEqualTo(200));

        // The request runs on the server's thread; the statistics are the
        // session factory's, so they see it — this proves they did.
        assertThat(few).isPositive();
        assertThat(many - few)
                .as("%d registrants cost %d queries and %d cost %d", FEW, few, MANY, many)
                .isLessThanOrEqualTo(SLACK);
    }

    private void register(Long classId, int count) {
        for (int i = 0; i < count; i++) {
            Long client = fixtures.client();
            inTransaction(() -> classRegistrationService.register(classId, client, null, "VISA", null));
        }
    }

    private int getStatus(String path, String token) {
        try {
            return java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder()
                            .uri(java.net.URI.create("http://localhost:" + port + path))
                            .header("Authorization", "Bearer " + token).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Distinct start times because two slots for one coach on one day at one
     * time are the case the schema refuses; five-minute steps keep 20 of them
     * inside a single morning.
     */
    private void seed(Long coachId, int count, int offset) {
        for (int i = 0; i < count; i++) {
            fixtures.paidSessionFor(coachId, new BigDecimal("500.00"),
                    SettlementStatus.RELEASED,
                    LocalTime.of(6, 0).plusMinutes((offset + i) * 5L));
        }
    }

    private long countQueries(Runnable work) {
        long before = statistics.getPrepareStatementCount();
        work.run();
        return statistics.getPrepareStatementCount() - before;
    }
}
