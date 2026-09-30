package com.example.fitlink.leaderboard.service;

import com.example.fitlink.leaderboard.service.LeaderboardScoring.Candidate;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The SQL behind the leaderboards: one aggregate per question, so a board costs
 * a handful of statements however many coaches and gyms there are.
 *
 * <p>Only FitLink activity counts: external bookings and class places (a coach's
 * or gym's own clients logged in-app, phase_bq) are left out, as is anything
 * without a client. Only providers open to clients are ranked — approved, and
 * not suspended (the rule SuspendedHiddenFromDiscoveryIT pins for search).
 */
@Component
@RequiredArgsConstructor
class LeaderboardQueries {

    private final JdbcTemplate jdbc;
    private final com.example.fitlink.file.service.FileStorageService files;

    // ── activation ───────────────────────────────────────────────────────────

    boolean isActivated() {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM leaderboard_state WHERE id = 1", Integer.class);
        return n != null && n > 0;
    }

    /** Writes the one-time switch. A second call, or a concurrent one, changes nothing. */
    void activate(LocalDateTime at) {
        jdbc.update("INSERT INTO leaderboard_state (id, activated_at) VALUES (1, ?) ON CONFLICT (id) DO NOTHING",
                Timestamp.valueOf(at));
    }

    /**
     * How many coaches have at least {@code threshold} EGP of credited earnings,
     * all time. "Credited" is exactly CoachEarningsService's rule (owner decision
     * 2026-09-26): the coach's own share of session, package and class payments,
     * COMPLETED, and no longer HELD in admin credit unless the coach's share was
     * sent on its own. Refunds are already off coach_payout_amount. The three
     * branches mirror PaymentRepository.findCredited{Session,Package,Class}
     * PaymentsByCoachIdSince — LeaderboardIT checks the two agree.
     *
     * <p>Returns a count only: which coaches qualified, and by how much, never
     * leaves this method.
     */
    int coachesWithCreditedEarningsAtLeast(BigDecimal threshold) {
        Integer n = jdbc.queryForObject("""
                WITH credited AS (
                    SELECT p.coach_payout_amount AS amount, b.coach_profile_id AS coach_id
                      FROM payments p JOIN bookings b ON b.id = p.booking_id
                     WHERE %1$s
                    UNION ALL
                    SELECT p.coach_payout_amount, cp.coach_profile_id
                      FROM payments p JOIN client_packages cp ON cp.id = p.client_package_id
                     WHERE %1$s
                    UNION ALL
                    SELECT p.coach_payout_amount, cs.coach_profile_id
                      FROM payments p
                      JOIN class_registrations r ON r.id = p.class_registration_id
                      JOIN class_schedules cs ON cs.id = r.class_schedule_id
                     WHERE %1$s
                )
                SELECT count(*) FROM (
                    SELECT coach_id FROM credited
                     WHERE coach_id IS NOT NULL
                     GROUP BY coach_id
                    HAVING COALESCE(SUM(amount), 0) >= ?
                ) qualified
                """.formatted(CREDITED), Integer.class, threshold);
        return n == null ? 0 : n;
    }

    private static final String CREDITED =
            "p.status = 'COMPLETED' AND (p.settlement_status <> 'HELD' OR p.coach_released_at IS NOT NULL)";

    // ── coach activity ───────────────────────────────────────────────────────

    /**
     * Every coach open to clients with at least one completed session, class or
     * package visit since {@code since}. A completed thing is: a FitLink booking
     * the coach completed; a place in a class the coach took, completed; a
     * session-count package visit the coach completed. "Cancelled by the
     * provider" is a FitLink booking the coach cancelled.
     */
    List<Candidate> coachCandidates(LocalDateTime since) {
        Timestamp t = Timestamp.valueOf(since);
        return jdbc.query(("""
                WITH ev AS (
                    SELECT b.coach_profile_id AS pid, b.client_profile_id AS cid, b.completed_at AS at
                      FROM bookings b
                     WHERE b.status = 'COMPLETED' AND b.booking_source = 'FITLINK'
                       AND b.client_profile_id IS NOT NULL AND b.completed_at >= ?
                    UNION ALL
                    SELECT cs.coach_profile_id, r.client_profile_id, r.completed_at
                      FROM class_registrations r JOIN class_schedules cs ON cs.id = r.class_schedule_id
                     WHERE r.status = 'COMPLETED' AND r.booking_source = 'FITLINK'
                       AND r.client_profile_id IS NOT NULL AND cs.coach_profile_id IS NOT NULL
                       AND r.completed_at >= ?
                    UNION ALL
                    SELECT pv.coach_profile_id, cp.client_profile_id, pv.completed_at
                      FROM package_visits pv JOIN client_packages cp ON cp.id = pv.client_package_id
                     WHERE pv.status = 'COMPLETED' AND pv.coach_profile_id IS NOT NULL
                       AND cp.client_profile_id IS NOT NULL AND pv.completed_at >= ?
                ),
                cancelled AS (
                    SELECT b.coach_profile_id AS pid, count(*) AS n
                      FROM bookings b
                     WHERE b.status = 'CANCELLED' AND b.cancelled_by = 'COACH'
                       AND b.booking_source = 'FITLINK' AND b.cancelled_at >= ?
                     GROUP BY b.coach_profile_id
                )
                """ + AGGREGATE + """
                  JOIN coach_profiles c ON c.id = a.pid
                  JOIN users u ON u.id = c.user_id
                 WHERE c.approval_status = 'APPROVED' AND u.status <> 'SUSPENDED'
                """).replace("{RATING}", "c"), CANDIDATE, t, t, t, t);
    }

    // ── gym activity ─────────────────────────────────────────────────────────

    /**
     * Every gym open to clients with at least one completed class place or
     * membership entry since {@code since}. An entry is a VALID scan of a
     * membership pass (QrVerificationService records one per accepted entry).
     * "Cancelled by the provider" is a FitLink class place the gym cancelled, or
     * the system cancelled because the gym's class had no coach.
     */
    List<Candidate> gymCandidates(LocalDateTime since) {
        Timestamp t = Timestamp.valueOf(since);
        return jdbc.query(("""
                WITH ev AS (
                    SELECT cs.gym_id AS pid, r.client_profile_id AS cid, r.completed_at AS at
                      FROM class_registrations r JOIN class_schedules cs ON cs.id = r.class_schedule_id
                     WHERE r.status = 'COMPLETED' AND r.booking_source = 'FITLINK'
                       AND r.client_profile_id IS NOT NULL AND r.completed_at >= ?
                    UNION ALL
                    SELECT m.gym_id, m.client_profile_id, e.scanned_at
                      FROM qr_scan_events e
                      JOIN qr_credentials q ON q.id = e.qr_credential_id
                      JOIN client_memberships m ON m.id = q.client_membership_id
                     WHERE e.outcome = 'VALID' AND e.scanned_at >= ?
                ),
                cancelled AS (
                    SELECT cs.gym_id AS pid, count(*) AS n
                      FROM class_registrations r JOIN class_schedules cs ON cs.id = r.class_schedule_id
                     WHERE r.status = 'CANCELLED' AND r.cancelled_by IN ('GYM', 'SYSTEM')
                       AND r.booking_source = 'FITLINK' AND r.cancelled_at >= ?
                     GROUP BY cs.gym_id
                )
                """ + AGGREGATE + """
                  JOIN gyms g ON g.id = a.pid
                  JOIN users u ON u.id = g.manager_user_id
                 WHERE g.approval_status = 'APPROVED' AND u.status <> 'SUSPENDED'
                """).replace("{RATING}", "g"), CANDIDATE, t, t, t);
    }

    /**
     * Shared tail of both candidate queries, after the {@code ev} (one row per
     * completed thing: provider, client, when) and {@code cancelled} CTEs. The
     * provider table's alias is spliced in for {RATING}.
     */
    private static final String AGGREGATE = """
            , per_client AS (
                SELECT pid, cid, count(*) AS n FROM ev GROUP BY pid, cid
            ),
            a AS (
                SELECT pid, count(*) AS completed,
                       count(DISTINCT date_trunc('week', at)) AS weeks
                  FROM ev WHERE pid IS NOT NULL GROUP BY pid
            ),
            cl AS (
                SELECT pid, count(*) AS clients, count(*) FILTER (WHERE n >= 2) AS repeat_clients
                  FROM per_client GROUP BY pid
            )
            SELECT a.pid AS id, a.completed, a.weeks, cl.clients, cl.repeat_clients,
                   COALESCE(x.n, 0) AS provider_cancelled,
                   {RATING}.average_rating, COALESCE({RATING}.rating_count, 0) AS rating_count
              FROM a
              JOIN cl ON cl.pid = a.pid
              LEFT JOIN cancelled x ON x.pid = a.pid
            """;

    private static final RowMapper<Candidate> CANDIDATE = (rs, i) -> new Candidate(
            rs.getLong("id"), rs.getLong("completed"), rs.getLong("clients"), rs.getLong("repeat_clients"),
            rs.getLong("provider_cancelled"), rs.getLong("weeks"),
            rs.getBigDecimal("average_rating"), rs.getInt("rating_count"));

    // ── what the board shows ─────────────────────────────────────────────────

    /** Public card fields for the ranked coaches only: name and photo. */
    Map<Long, Card> coachCards(Collection<Long> ids) {
        return cards("""
                SELECT c.id, u.full_name AS name, c.photo_image AS image,
                       f.id AS file_id, f.content_type AS file_type
                  FROM coach_profiles c JOIN users u ON u.id = c.user_id
                  LEFT JOIN files f ON f.id = c.photo_file_id
                 WHERE c.id = ANY (?)
                """, ids);
    }

    /** Public card fields for the ranked gyms only: business name and cover. */
    Map<Long, Card> gymCards(Collection<Long> ids) {
        return cards("""
                SELECT g.id, g.business_name AS name, g.cover_image AS image,
                       f.id AS file_id, f.content_type AS file_type
                  FROM gyms g LEFT JOIN files f ON f.id = g.cover_file_id
                 WHERE g.id = ANY (?)
                """, ids);
    }

    record Card(String name, String image) {}

    /** The R2 picture when there is one (both are public), else the pre-R2 inline value. */
    private String image(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.util.UUID fileId = rs.getObject("file_id", java.util.UUID.class);
        return fileId != null ? files.publicUrl(fileId, rs.getString("file_type")) : rs.getString("image");
    }

    private Map<Long, Card> cards(String sql, Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return jdbc.query(con -> {
                    var ps = con.prepareStatement(sql);
                    ps.setArray(1, con.createArrayOf("bigint", ids.toArray()));
                    return ps;
                }, (rs, i) -> Map.entry(rs.getLong("id"), new Card(rs.getString("name"), image(rs))))
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
