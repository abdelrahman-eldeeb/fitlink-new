package com.example.fitlink.fitness.provider;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.service.OAuthStateService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * DEV_ONLY — a stand-in WHOOP, in memory, for development and tests (phase_cg).
 * Active only when {@code fitlink.fitness.whoop.enabled} is not true and
 * {@code fitlink.fitness.whoop.mock-enabled=true}. The prod profile refuses to
 * start with it on (ProductionSafetyCheck), and the app labels it "DEV" wherever
 * its data shows, so it can never pass for a real WHOOP account.
 *
 * <p>Nothing it produces is written anywhere until a client presses Connect
 * WHOOP on a development server; no real account is ever given data.
 *
 * <h2>What it imitates</h2>
 * <ul>
 *   <li><b>Consent:</b> the authorisation URL is FitLink's own callback with a
 *       mock code — what an approved consent does.</li>
 *   <li><b>Members:</b> one stable WHOOP user id per FitLink account
 *       (700000000 + user id).</li>
 *   <li><b>Tokens:</b> one hour; <b>refresh tokens rotate</b> like WHOOP's (the
 *       old one stops working when used).</li>
 *   <li><b>Data:</b> 14 days of cycles, recoveries, main sleeps (and a nap,
 *       which must not show) and workouts, the same numbers every time for one
 *       member. Today's cycle is still open (no end).</li>
 *   <li><b>Failures, on demand:</b> {@link #revokeMember} (WHOOP access
 *       withdrawn: data calls 401), {@link #expireGrant} (the refresh token
 *       refused), {@link #failNext} (an outage or a rate limit),
 *       {@link #setEmpty} (a member with no data).</li>
 *   <li><b>Webhooks:</b> signed with {@link #MOCK_WEBHOOK_SECRET} the way WHOOP
 *       signs with the client secret.</li>
 * </ul>
 */
@Component
@ConditionalOnExpression("'${fitlink.fitness.whoop.enabled:false}' != 'true' "
        + "and '${fitlink.fitness.whoop.mock-enabled:false}' == 'true'")
public class MockWhoopProvider implements HealthFitnessProvider, DevOnlyProvider {

    public static final long MEMBER_BASE = 700_000_000L;
    /** DEV_ONLY. Not a secret: it signs mock webhooks and nothing else. */
    public static final String MOCK_WEBHOOK_SECRET = "dev-only-mock-whoop-webhook-secret";
    static final int DAYS = 14;

    private final OAuthStateService oauthStateService;
    private final String callbackUrl;

    private final Map<String, String> accessTokens = new ConcurrentHashMap<>();
    private final Map<String, String> refreshTokens = new ConcurrentHashMap<>();
    private final Set<String> empty = ConcurrentHashMap.newKeySet();
    /** member → extra workouts added for webhook simulation. */
    private final Map<String, List<ProviderHealth.Workout>> added = new ConcurrentHashMap<>();
    private final Set<String> deletedWorkouts = ConcurrentHashMap.newKeySet();
    private volatile ProviderCallException.Kind failNext;

    public MockWhoopProvider(OAuthStateService oauthStateService,
                             @Value("${fitlink.backend.base-url:http://localhost:8080}") String backendBaseUrl) {
        this.oauthStateService = oauthStateService;
        this.callbackUrl = backendBaseUrl + "/api/fitness/whoop/callback";
    }

    @Override public FitnessProviderType getType() { return FitnessProviderType.WHOOP; }
    @Override public boolean isConfigured() { return true; }

    // ── OAuth ────────────────────────────────────────────────────────────────

    @Override
    public String buildAuthorizationUrl(String state) {
        Long userId = oauthStateService.peekUserId(state)
                .orElseThrow(() -> new ConflictException("Could not start the mock WHOOP connection."));
        return UriComponentsBuilder.fromUriString(callbackUrl)
                .queryParam("code", "mock." + memberIdForUser(userId) + "." + UUID.randomUUID())
                .queryParam("state", state)
                .build().encode().toUriString();
    }

    @Override
    public ProviderTokens exchangeCode(String code) {
        String[] parts = code == null ? new String[0] : code.split("\\.");
        if (parts.length != 3 || !parts[0].equals("mock")) {
            throw new ConflictException("Could not reach WHOOP. Please try again.");
        }
        return issue(parts[1], true);
    }

    @Override
    public ProviderTokens refreshTokens(String refreshToken) {
        String member = refreshTokens.remove(refreshToken);   // rotates: the old one is spent
        if (member == null) {
            throw new ProviderCallException(ProviderCallException.Kind.UNAUTHORIZED, "Refresh token refused.");
        }
        accessTokens.values().removeIf(member::equals);       // WHOOP invalidates the old access token
        return issue(member, false);
    }

    private ProviderTokens issue(String member, boolean withUser) {
        String access = "mock-whoop-access-" + UUID.randomUUID();
        String refresh = "mock-whoop-refresh-" + UUID.randomUUID();
        accessTokens.put(access, member);
        refreshTokens.put(refresh, member);
        return new ProviderTokens(access, refresh, LocalDateTime.now().plusHours(1),
                "offline read:profile read:cycles read:recovery read:sleep read:workout",
                withUser ? member : null);
    }

    @Override
    public void revoke(String accessToken) {
        String member = accessTokens.get(accessToken);
        if (member != null) revokeMember(member);
    }

    // ── Data ─────────────────────────────────────────────────────────────────

    @Override
    public ProviderHealth.Batch fetchHealth(String accessToken, LocalDateTime since) {
        ProviderCallException.Kind fail = failNext;
        if (fail != null) {
            failNext = null;
            throw new ProviderCallException(fail, fail == ProviderCallException.Kind.RATE_LIMITED
                    ? "WHOOP is busy. Please try again in a few minutes." : "Could not reach WHOOP. Please try again.");
        }
        String member = accessTokens.get(accessToken);
        if (member == null) {
            throw new ProviderCallException(ProviderCallException.Kind.UNAUTHORIZED, "WHOOP refused FitLink's access.");
        }
        if (empty.contains(member)) return ProviderHealth.Batch.empty();

        List<ProviderHealth.Cycle> cycles = new ArrayList<>();
        List<ProviderHealth.Recovery> recoveries = new ArrayList<>();
        List<ProviderHealth.Sleep> sleeps = new ArrayList<>();
        List<ProviderHealth.Workout> workouts = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int d = 0; d < DAYS; d++) {
            LocalDate day = today.minusDays(d);
            Random r = new Random(Long.parseLong(member) * 31 + day.toEpochDay());
            LocalDateTime start = day.atTime(7, 0);
            if (start.isBefore(since)) continue;
            String cycleId = String.valueOf(day.toEpochDay() * 1000 + Long.parseLong(member) % 1000);
            String sleepId = UUID.nameUUIDFromBytes((member + ":sleep:" + day).getBytes()).toString();
            boolean open = d == 0;
            cycles.add(new ProviderHealth.Cycle(cycleId, start, open ? null : start.plusDays(1),
                    round1((open ? 4 : 8) + r.nextDouble() * 10), 58 + r.nextInt(20), 140 + r.nextInt(45),
                    round1(7000 + r.nextDouble() * 6000)));
            long asleep = (long) ((6.0 + r.nextDouble() * 2.5) * 3_600_000);
            sleeps.add(new ProviderHealth.Sleep(sleepId, cycleId, day.minusDays(1).atTime(23, 15),
                    start.minusMinutes(5), false, asleep, asleep + 1_800_000L,
                    (double) (60 + r.nextInt(38)), (double) (82 + r.nextInt(15)), round1(14 + r.nextDouble() * 3)));
            if (d % 4 == 1) {
                sleeps.add(new ProviderHealth.Sleep(UUID.nameUUIDFromBytes((member + ":nap:" + day).getBytes()).toString(),
                        cycleId, day.atTime(14, 0), day.atTime(14, 40), true, 2_000_000L, 2_400_000L,
                        null, null, null));
            }
            recoveries.add(new ProviderHealth.Recovery(cycleId, sleepId, 25 + r.nextInt(75),
                    round1(35 + r.nextDouble() * 60), 48 + r.nextInt(16), round1(95 + r.nextDouble() * 4),
                    round1(33 + r.nextDouble() * 1.5)));
            if (d % 2 == 0 && d > 0) {
                String id = UUID.nameUUIDFromBytes((member + ":workout:" + day).getBytes()).toString();
                if (!deletedWorkouts.contains(id)) {
                    String[] sports = {"Running", "Functional Fitness", "Cycling", "Weightlifting"};
                    workouts.add(new ProviderHealth.Workout(id, sports[d / 2 % sports.length],
                            day.atTime(LocalTime.of(18, 0)), day.atTime(LocalTime.of(18, 50)),
                            round1(6 + r.nextDouble() * 9), 120 + r.nextInt(30), 160 + r.nextInt(30),
                            round1(1500 + r.nextDouble() * 1500), d / 2 % 4 == 0 ? 8000.0 : null));
                }
            }
        }
        for (ProviderHealth.Workout w : added.getOrDefault(member, List.of())) {
            if (!deletedWorkouts.contains(w.workoutId()) && !w.start().isBefore(since)) workouts.add(w);
        }
        return new ProviderHealth.Batch(cycles, recoveries, sleeps, workouts);
    }

    @Override
    public boolean verifyWebhookSignature(String timestamp, byte[] rawBody, String signature) {
        return WhoopMapper.signatureMatches(MOCK_WEBHOOK_SECRET, timestamp, rawBody, signature);
    }

    // ── Simulation (MockWhoopController and tests) ───────────────────────────

    public String memberIdForUser(Long userId) {
        return String.valueOf(MEMBER_BASE + userId);
    }

    /** The member withdrew FitLink's access in the WHOOP app. */
    public void revokeMember(String member) {
        accessTokens.values().removeIf(member::equals);
        refreshTokens.values().removeIf(member::equals);
    }

    /** The refresh token stops working; the current access token is untouched. */
    public void expireGrant(String member) {
        refreshTokens.values().removeIf(member::equals);
    }

    /** The next data call fails this way, once. */
    public void failNext(ProviderCallException.Kind kind) {
        this.failNext = kind;
    }

    public void setEmpty(String member, boolean noData) {
        if (noData) empty.add(member); else empty.remove(member);
    }

    /** A workout recorded just now; returns its id. */
    public String addWorkout(String member) {
        String id = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now().withNano(0);
        added.computeIfAbsent(member, m -> new java.util.concurrent.CopyOnWriteArrayList<>())
                .add(new ProviderHealth.Workout(id, "Running", now.minusMinutes(45), now, 11.2, 148, 182, 2300.0, 7500.0));
        return id;
    }

    public void deleteWorkout(String workoutId) {
        deletedWorkouts.add(workoutId);
    }

    /** Back to the seeded state (tests). */
    public void reset() {
        accessTokens.clear();
        refreshTokens.clear();
        empty.clear();
        added.clear();
        deletedWorkouts.clear();
        failNext = null;
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
