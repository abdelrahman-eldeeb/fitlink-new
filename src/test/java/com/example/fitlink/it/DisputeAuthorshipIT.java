package com.example.fitlink.it;

import com.example.fitlink.it.support.Fixtures.Session;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.SettlementStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * FL-05 (audit 2026-09-18). Reporting a problem used to take the booking id and
 * the reporter's user id from the request body with no check, so one client
 * could file reports against any coach's bookings — and five reports suspend
 * the coach. The fifth report also crashed with a 500, so the automatic
 * suspension had never worked for anyone. Both are pinned here.
 */
class DisputeAuthorshipIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("500.00");

    private Session completedSession(Long coachId, int hour) {
        Session s = fixtures.paidSessionFor(coachId, PRICE, SettlementStatus.HELD, LocalTime.of(hour, 0));
        jdbc.update("UPDATE bookings SET status = 'COMPLETED', scheduled_start = now() - interval '2 hour', "
                + "scheduled_end = now() - interval '1 hour' WHERE id = ?", s.bookingId());
        return s;
    }

    private HttpReply report(Long bookingId, String token) {
        return post("/api/disputes", token, null, "{\"bookingId\":" + bookingId + ",\"reason\":\"it went badly\"}");
    }


    @Test
    @DisplayName("A client cannot report someone else's session, even naming that client's user id")
    void strangerIsRefused() {
        Session s = completedSession(fixtures.coach(), 9);
        String stranger = fixtures.tokenForClient(fixtures.client());

        var reply = post("/api/disputes", stranger, null, "{\"bookingId\":" + s.bookingId()
                + ",\"raisedByUserId\":" + s.clientUserId() + ",\"reason\":\"not mine\"}");

        assertThat(reply.status()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM disputes", Integer.class)).isZero();
    }

    @Test
    @DisplayName("A coach cannot report a session at all")
    void coachIsRefused() {
        Session s = completedSession(fixtures.coach(), 9);
        assertThat(report(s.bookingId(), fixtures.tokenForCoach(s.coachProfileId())).status()).isIn(403, 404);
    }

    @Test
    @DisplayName("A session that has not happened yet cannot be reported")
    void futureSessionIsRefused() {
        Session s = fixtures.paidSessionFor(fixtures.coach(), PRICE, SettlementStatus.HELD, LocalTime.of(9, 0));
        assertThat(report(s.bookingId(), fixtures.tokenForClient(s.clientProfileId())).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("The report is filed under the signed-in client, whatever the body says")
    void raiserComesFromTheSession() {
        Session s = completedSession(fixtures.coach(), 9);
        Long someoneElse = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?",
                Long.class, fixtures.client());

        var reply = post("/api/disputes", fixtures.tokenForClient(s.clientProfileId()), null,
                "{\"bookingId\":" + s.bookingId() + ",\"raisedByUserId\":" + someoneElse + ",\"reason\":\"x\"}");

        assertThat(reply.status()).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT raised_by_user_id FROM disputes WHERE booking_id = ?",
                Long.class, s.bookingId())).isEqualTo(s.clientUserId());
    }

    @Test
    @DisplayName("Five genuine reports suspend the coach — the fifth no longer fails with a 500")
    void fifthReportSuspends() {
        Long coach = fixtures.coach();
        for (int i = 0; i < 5; i++) {
            Session s = completedSession(coach, 8 + i);
            var reply = report(s.bookingId(), fixtures.tokenForClient(s.clientProfileId()));
            assertThat(reply.status()).as("report #" + (i + 1)).isEqualTo(201);
        }
        Long coachUser = jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, coachUser))
                .isEqualTo("SUSPENDED");
    }
}
