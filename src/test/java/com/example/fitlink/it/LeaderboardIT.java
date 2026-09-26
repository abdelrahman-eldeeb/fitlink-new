package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.reporting.model.ReportPeriod;
import com.example.fitlink.reporting.service.CoachEarningsService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Explore leaderboards (phase_bx, owner brief 2026-09-26).
 *
 * <p>Hidden until 10 coaches each have 10,000 EGP of credited earnings, then on
 * for good; ranked by performance over 90 days, never by money; ten entries per
 * board; nothing but rank, id, name and image on the wire.
 */
class LeaderboardIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PATH = "/api/explore/leaderboards";
    private static final BigDecimal TEN_K = new BigDecimal("10000.00");

    @Autowired private CoachEarningsService coachEarningsService;

    private String clientToken;

    @BeforeEach
    void client() {
        clientToken = fixtures.tokenForClient(fixtures.client());
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private JsonNode board() {
        HttpReply reply = httpGet(PATH, clientToken);
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        try {
            return JSON.readTree(reply.body());
        } catch (Exception e) {
            throw new AssertionError("not JSON: " + reply.body(), e);
        }
    }

    private boolean enabled() {
        return board().get("enabled").asBoolean();
    }

    private static List<Long> ids(JsonNode entries) {
        return StreamSupport.stream(entries.spliterator(), false).map(e -> e.get("id").asLong()).toList();
    }

    /** A coach with {@code amount} of their own share in the given settlement state. */
    private Long coachWithEarnings(BigDecimal amount, SettlementStatus settlement) {
        Long coach = fixtures.coach();
        fixtures.paidSessionFor(coach, amount, settlement, LocalTime.of(10, 0));
        return coach;
    }

    private List<Long> coachesAt(int n, BigDecimal amount) {
        List<Long> coaches = new ArrayList<>();
        for (int i = 0; i < n; i++) coaches.add(coachWithEarnings(amount, SettlementStatus.RELEASED));
        return coaches;
    }

    /** Switches the boards on without building ten coaches' worth of money. */
    private void activated() {
        jdbc.update("INSERT INTO leaderboard_state (id, activated_at) VALUES (1, now())");
    }

    private Long slot(Long coach) {
        return jdbc.queryForObject("""
                INSERT INTO availability_slots (coach_profile_id, slot_date, start_time, end_time)
                VALUES (?, CURRENT_DATE, '10:00', '11:00') RETURNING id
                """, Long.class, coach);
    }

    /** A FitLink session the coach completed {@code daysAgo} days ago. */
    private void completedSession(Long coach, Long client, int daysAgo) {
        LocalDateTime at = LocalDateTime.now().minusDays(daysAgo);
        jdbc.update("""
                INSERT INTO bookings (client_profile_id, coach_profile_id, availability_slot_id, session_type,
                                      status, scheduled_start, scheduled_end, price, completed_at, completed_by)
                VALUES (?, ?, ?, 'INDIVIDUAL', 'COMPLETED', ?, ?, 100, ?, 'COACH')
                """, client, coach, slot(coach), Timestamp.valueOf(at.minusHours(1)), Timestamp.valueOf(at),
                Timestamp.valueOf(at));
    }

    /** The coach cancelled a FitLink session on a client. */
    private void coachCancelled(Long coach, Long client) {
        LocalDateTime at = LocalDateTime.now().minusDays(1);
        jdbc.update("""
                INSERT INTO bookings (client_profile_id, coach_profile_id, availability_slot_id, session_type,
                                      status, scheduled_start, scheduled_end, price, cancelled_at, cancelled_by)
                VALUES (?, ?, ?, 'INDIVIDUAL', 'CANCELLED', ?, ?, 100, ?, 'COACH')
                """, client, coach, slot(coach), Timestamp.valueOf(at.plusDays(2)),
                Timestamp.valueOf(at.plusDays(2).plusHours(1)), Timestamp.valueOf(at));
    }

    /** A place in one of the gym's classes that was completed {@code daysAgo} days ago. */
    private void completedClassPlace(Long gym, Long client, int daysAgo) {
        Long schedule = fixtures.classSchedule(gym, 10);
        jdbc.update("""
                INSERT INTO class_registrations (class_schedule_id, client_profile_id, status, payment_method,
                                                 completed_at, completed_by)
                VALUES (?, ?, 'COMPLETED', 'VISA', ?, 'GYM')
                """, schedule, client, Timestamp.valueOf(LocalDateTime.now().minusDays(daysAgo)));
    }

    // ── the activation gate ───────────────────────────────────────────────

    @Test
    @DisplayName("9 coaches at 10,000 EGP: hidden, and the answer says nothing about why or how close")
    void nineCoachesKeepItHidden() {
        coachesAt(9, TEN_K);

        JsonNode body = board();

        assertThat(body.get("enabled").asBoolean()).isFalse();
        assertThat(body.get("coaches")).isEmpty();
        assertThat(body.get("gyms")).isEmpty();
        assertThat(fieldNames(body)).containsExactlyInAnyOrder("enabled", "coaches", "gyms");
    }

    @Test
    @DisplayName("exactly 10 coaches at exactly 10,000 EGP: on")
    void tenCoachesAtExactlyTheThreshold() {
        List<Long> coaches = coachesAt(10, TEN_K);

        assertThat(enabled()).isTrue();
        // The gate reads the same money the coach's Earnings screen totals.
        for (Long coach : coaches) {
            assertThat(coachEarningsService.getEarnings(coach, ReportPeriod.ALL).totalEarnings())
                    .isEqualByComparingTo(TEN_K);
        }
    }

    @Test
    @DisplayName("11 or more qualifying coaches: on")
    void elevenCoaches() {
        coachesAt(11, new BigDecimal("12500.00"));

        assertThat(enabled()).isTrue();
    }

    @Test
    @DisplayName("9,999.99 does not count; when that coach's earnings pass 10,000 the boards come on")
    void justBelowThenAbove() {
        coachesAt(9, TEN_K);
        Long almost = coachWithEarnings(new BigDecimal("9999.99"), SettlementStatus.RELEASED);

        assertThat(enabled()).isFalse();

        fixtures.paidSessionFor(almost, new BigDecimal("0.01"), SettlementStatus.RELEASED, LocalTime.of(12, 0));

        assertThat(enabled()).isTrue();
    }

    @Test
    @DisplayName("money still HELD in admin credit is not credited earnings; sent on its own, it is")
    void heldMoneyDoesNotCount() {
        coachesAt(9, TEN_K);
        Long held = coachWithEarnings(TEN_K, SettlementStatus.HELD);

        assertThat(enabled()).isFalse();

        jdbc.update("UPDATE payments SET coach_released_at = now() WHERE booking_id IN "
                + "(SELECT id FROM bookings WHERE coach_profile_id = ?)", held);

        assertThat(enabled()).isTrue();
    }

    @Test
    @DisplayName("once on, stays on: refunds pushing coaches back under the line do not hide the boards")
    void staysOn() {
        coachesAt(10, TEN_K);
        assertThat(enabled()).isTrue();

        jdbc.update("UPDATE payments SET coach_payout_amount = 0");

        assertThat(enabled()).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM leaderboard_state", Integer.class)).isEqualTo(1);
    }

    // ── the ranking ───────────────────────────────────────────────────────

    @Test
    @DisplayName("100 active coaches: the top 10 only, ranked 1..10, ties settled by the older profile")
    void hundredCoachesTopTen() {
        activated();
        Long client = fixtures.client();
        Long regular = fixtures.client();
        List<Long> stars = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            Long coach = fixtures.coach();
            completedSession(coach, client, 3);
            if (i % 8 == 0) { // 13 of them: more sessions, a returning client
                completedSession(coach, regular, 10);
                completedSession(coach, regular, 20);
                stars.add(coach);
            }
        }

        JsonNode coaches = board().get("coaches");

        assertThat(coaches).hasSize(10);
        // The 13 stars are identical on every measure, so the ten with the lowest ids win, in id order.
        assertThat(ids(coaches)).containsExactlyElementsOf(stars.subList(0, 10));
        for (int i = 0; i < 10; i++) assertThat(coaches.get(i).get("rank").asInt()).isEqualTo(i + 1);
    }

    @Test
    @DisplayName("100 active gyms: the top 10 only")
    void hundredGymsTopTen() {
        activated();
        Long client = fixtures.client();
        List<Long> gyms = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            Long gym = fixtures.gym();
            completedClassPlace(gym, client, 2);
            gyms.add(gym);
        }
        // Gym #50 fills more classes, with a returning client: first place.
        completedClassPlace(gyms.get(50), client, 9);
        completedClassPlace(gyms.get(50), fixtures.client(), 16);

        JsonNode board = board().get("gyms");

        assertThat(board).hasSize(10);
        assertThat(ids(board).get(0)).isEqualTo(gyms.get(50));
        assertThat(board.get(0).get("name").asText()).startsWith("IT Gym ");
    }

    @Test
    @DisplayName("revenue is not a performance input: a flood of money for the weaker coach changes nothing")
    void revenueDoesNotMoveTheRanking() {
        activated();
        Long client = fixtures.client();
        Long strong = fixtures.coach();
        Long weak = fixtures.coach();
        completedSession(strong, client, 2);
        completedSession(strong, client, 9);
        completedSession(weak, fixtures.client(), 2);

        List<Long> before = ids(board().get("coaches"));
        fixtures.paidSessionFor(weak, new BigDecimal("500000.00"), SettlementStatus.RELEASED, LocalTime.of(9, 0));
        List<Long> after = ids(board().get("coaches"));

        assertThat(before).containsExactly(strong, weak);
        assertThat(after).isEqualTo(before);
    }

    @Test
    @DisplayName("cancelling on clients costs a coach their place against an otherwise identical one")
    void coachCancellationsCount() {
        activated();
        Long flaky = fixtures.coach(); // created first: would win the id tie-break
        Long reliable = fixtures.coach();
        Long client = fixtures.client();
        completedSession(flaky, client, 2);
        completedSession(reliable, client, 2);
        coachCancelled(flaky, client);

        assertThat(ids(board().get("coaches"))).containsExactly(reliable, flaky);
    }

    @Test
    @DisplayName("gym entries on a membership pass count as gym activity; refused scans do not")
    void membershipEntriesCount() {
        activated();
        Long client = fixtures.client();
        Long withEntries = fixtures.gym();
        Long withRefusals = fixtures.gym();
        Long idle = fixtures.gym();
        completedClassPlace(withRefusals, fixtures.client(), 30);
        membershipScan(withEntries, client, "VALID", 1);
        membershipScan(withEntries, client, "VALID", 8);
        membershipScan(withRefusals, client, "EXPIRED", 1);
        membershipScan(idle, client, "NOT_AUTHORIZED", 1);

        assertThat(ids(board().get("gyms"))).containsExactly(withEntries, withRefusals);
    }

    private void membershipScan(Long gym, Long client, String outcome, int daysAgo) {
        Long tier = fixtures.membershipTier(gym, new BigDecimal("300.00"));
        Long membership = jdbc.queryForObject("""
                INSERT INTO client_memberships (client_profile_id, membership_tier_id, gym_id, starts_at, expires_at,
                                                price_paid, purchased_at, payment_confirmation_status)
                VALUES (?, ?, ?, CURRENT_DATE - 20, CURRENT_DATE + 10, 300, now() - interval '20 days', 'CONFIRMED')
                RETURNING id
                """, Long.class, client, tier, gym);
        String unique = java.util.UUID.randomUUID().toString();
        Long credential = jdbc.queryForObject("""
                INSERT INTO qr_credentials (public_id, token_hash, token_encrypted, purpose, settlement_mode,
                                            client_membership_id, subject_user_id, single_use, expires_at)
                VALUES (?::uuid, ?, ?, 'MEMBERSHIP', 'RELEASE_HELD', ?,
                        (SELECT user_id FROM client_profiles WHERE id = ?), false, now() + interval '30 days')
                RETURNING id
                """, Long.class, unique, "h-" + unique, "e-" + unique, membership, client);
        jdbc.update("INSERT INTO qr_scan_events (qr_credential_id, outcome, scanned_at) VALUES (?, ?, ?)",
                credential, outcome, Timestamp.valueOf(LocalDateTime.now().minusDays(daysAgo)));
    }

    @Test
    @DisplayName("only FitLink activity inside 90 days, by providers open to clients")
    void whatCounts() {
        activated();
        Long client = fixtures.client();
        Long live = fixtures.coach();
        Long stale = fixtures.coach();
        Long suspended = fixtures.coach();
        Long external = fixtures.coach();
        completedSession(live, client, 5);
        completedSession(stale, client, 120);
        completedSession(suspended, client, 5);
        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = (SELECT user_id FROM coach_profiles WHERE id = ?)",
                suspended);
        jdbc.update("""
                INSERT INTO bookings (coach_profile_id, availability_slot_id, session_type, status, scheduled_start,
                                      scheduled_end, price, completed_at, booking_source, external_client_name,
                                      external_client_phone, payment_confirmation_status)
                VALUES (?, ?, 'INDIVIDUAL', 'COMPLETED', now() - interval '2 hours', now() - interval '1 hour', 0,
                        now() - interval '1 hour', 'EXTERNAL', 'Walk-in', '01000000000', 'NOT_APPLICABLE')
                """, external, slot(external));

        assertThat(ids(board().get("coaches"))).containsExactly(live);
    }

    // ── what goes over the wire ───────────────────────────────────────────

    @Test
    @DisplayName("an entry is rank, id, name and image — no score, no revenue, no activation numbers")
    void responseCarriesNoInternals() {
        List<Long> coaches = coachesAt(10, TEN_K);
        Long client = fixtures.client();
        completedSession(coaches.get(0), client, 1);
        jdbc.update("UPDATE coach_profiles SET photo_image = 'data:image/png;base64,AAAA' WHERE id = ?", coaches.get(0));
        Long gym = fixtures.gym();
        completedClassPlace(gym, client, 1);

        HttpReply reply = httpGet(PATH, clientToken);
        JsonNode body = board();

        assertThat(fieldNames(body)).containsExactlyInAnyOrder("enabled", "coaches", "gyms");
        JsonNode coach = body.get("coaches").get(0);
        assertThat(fieldNames(coach)).containsExactlyInAnyOrder("rank", "id", "name", "image");
        assertThat(coach.get("id").asLong()).isEqualTo(coaches.get(0));
        assertThat(coach.get("image").asText()).isEqualTo("data:image/png;base64,AAAA");
        JsonNode gymEntry = body.get("gyms").get(0);
        // A gym with no cover image: the key is simply absent (nulls are omitted).
        assertThat(fieldNames(gymEntry)).isSubsetOf("rank", "id", "name", "image");
        String raw = reply.body().toLowerCase();
        assertThat(raw).doesNotContain("revenue", "score", "earning", "10000", "threshold", "amount");
    }

    @Test
    @DisplayName("an entry's id opens that coach's / gym's existing public profile")
    void idsOpenProfiles() {
        activated();
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        Long gym = fixtures.gym();
        completedSession(coach, client, 1);
        completedClassPlace(gym, client, 1);
        JsonNode body = board();

        HttpReply coachProfile = httpGet("/api/coaches/" + body.get("coaches").get(0).get("id").asLong(), clientToken);
        HttpReply gymProfile = httpGet("/api/gyms/" + body.get("gyms").get(0).get("id").asLong(), clientToken);

        assertThat(coachProfile.status()).as(coachProfile.body()).isEqualTo(200);
        assertThat(gymProfile.status()).as(gymProfile.body()).isEqualTo(200);
    }

    @Test
    @DisplayName("normal rules apply: signed out is refused; every signed-in role may read the boards")
    void authorization() {
        assertThat(httpGet(PATH, null).status()).isEqualTo(401);
        assertThat(httpGet(PATH, "not-a-real-token").status()).isEqualTo(401);

        Long coach = fixtures.coach();
        Long gym = fixtures.gym();
        assertThat(httpGet(PATH, fixtures.tokenForCoach(coach)).status()).isEqualTo(200);
        assertThat(httpGet(PATH, fixtures.tokenForGymManager(gym)).status()).isEqualTo(200);
        assertThat(httpGet(PATH, fixtures.adminToken()).status()).isEqualTo(200);
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) names.add(it.next());
        return names;
    }
}
