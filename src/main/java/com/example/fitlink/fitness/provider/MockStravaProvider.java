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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A stand-in Strava for development and tests, in memory. Active only when
 * {@code fitlink.fitness.strava.enabled} is not true and
 * {@code fitlink.fitness.strava.mock-enabled=true}; the prod profile refuses
 * to start with it on (ProductionSafetyCheck).
 *
 * <h2>What it imitates</h2>
 * <ul>
 *   <li><b>Consent:</b> the authorisation URL is FitLink's own callback with a
 *       mock code, so "Connect Strava" goes straight back into the app the way
 *       an approved consent does.</li>
 *   <li><b>Athletes:</b> each FitLink account gets one stable athlete id
 *       (900000000 + user id), so disconnecting and reconnecting finds the
 *       same runs, as with a real Strava account.</li>
 *   <li><b>Data:</b> eight seeded activities per athlete over the last weeks
 *       (one is a ride, which the sync must skip; one is 400 days old, outside
 *       the default import window). The list leaves out calories and
 *       description, as Strava's does; the single read has them.</li>
 *   <li><b>Tokens:</b> live until {@link #revokeAthlete} or {@link #revoke};
 *       after that every data call answers UNAUTHORIZED and refresh fails, the
 *       way a user revoking access on strava.com behaves.</li>
 * </ul>
 * {@link #addRun}, {@link #updateRun} and {@link #deleteRun} change an
 * athlete's data so a webhook event about it can be simulated
 * ({@code MockStravaController}).
 */
@Component
@ConditionalOnExpression("'${fitlink.fitness.strava.enabled:false}' != 'true' "
        + "and '${fitlink.fitness.strava.mock-enabled:false}' == 'true'")
public class MockStravaProvider implements StravaProvider, DevOnlyProvider {

    public static final long ATHLETE_BASE = 900_000_000L;

    private final OAuthStateService oauthStateService;
    private final String callbackUrl;

    /** athlete id → activity id → activity, newest inserted last. */
    private final Map<String, Map<String, ProviderActivity>> activities = new ConcurrentHashMap<>();
    /** live access/refresh token → athlete id */
    private final Map<String, String> accessTokens = new ConcurrentHashMap<>();
    private final Map<String, String> refreshTokens = new ConcurrentHashMap<>();
    private final AtomicLong nextActivityId = new AtomicLong(17_000_000_000L);

    public MockStravaProvider(OAuthStateService oauthStateService,
                              @Value("${fitlink.backend.base-url:http://localhost:8080}") String backendBaseUrl) {
        this.oauthStateService = oauthStateService;
        this.callbackUrl = backendBaseUrl + "/api/fitness/strava/callback";
    }

    @Override public FitnessProviderType getType() { return FitnessProviderType.STRAVA; }
    @Override public boolean isConfigured() { return true; }

    // ── OAuth ────────────────────────────────────────────────────────────────

    @Override
    public String buildAuthorizationUrl(String state) {
        Long userId = oauthStateService.peekUserId(state)
                .orElseThrow(() -> new ConflictException("Could not start the mock Strava connection."));
        return UriComponentsBuilder.fromUriString(callbackUrl)
                .queryParam("code", "mock." + (ATHLETE_BASE + userId) + "." + UUID.randomUUID())
                .queryParam("state", state)
                .build().encode().toUriString();
    }

    @Override
    public ProviderTokens exchangeCode(String code) {
        String[] parts = code == null ? new String[0] : code.split("\\.");
        if (parts.length != 3 || !parts[0].equals("mock")) {
            throw new ConflictException("Could not reach Strava. Please try again.");
        }
        return issue(parts[1]);
    }

    @Override
    public ProviderTokens refreshTokens(String refreshToken) {
        String athlete = refreshTokens.remove(refreshToken);
        if (athlete == null) {
            // What Strava's token endpoint does for a revoked grant (400).
            throw new ProviderCallException(ProviderCallException.Kind.UNAUTHORIZED, "Refresh token refused.");
        }
        ProviderTokens fresh = issue(athlete);
        return new ProviderTokens(fresh.accessToken(), fresh.refreshToken(), fresh.expiresAt(),
                fresh.scopes(), null);
    }

    private ProviderTokens issue(String athlete) {
        String access = "mock-access-" + UUID.randomUUID();
        String refresh = "mock-refresh-" + UUID.randomUUID();
        accessTokens.put(access, athlete);
        refreshTokens.put(refresh, athlete);
        return new ProviderTokens(access, refresh, LocalDateTime.now().plusHours(6),
                "read,activity:read_all", athlete);
    }

    @Override
    public void revoke(String accessToken) {
        String athlete = accessTokens.get(accessToken);
        if (athlete != null) revokeAthlete(athlete);
    }

    /** The athlete withdrew FitLink's access on strava.com. */
    public void revokeAthlete(String athlete) {
        accessTokens.values().removeIf(athlete::equals);
        refreshTokens.values().removeIf(athlete::equals);
    }

    /** Makes the athlete's current access token count as expired, so the next
     *  call goes through a refresh. For tests. */
    public void expireAccessTokens(String athlete) {
        accessTokens.values().removeIf(athlete::equals);
    }

    // ── Data ─────────────────────────────────────────────────────────────────

    @Override
    public List<ProviderActivity> fetchActivities(String accessToken, LocalDate since) {
        String athlete = athleteFor(accessToken);
        LocalDateTime from = since.atStartOfDay();
        return store(athlete).values().stream()
                .filter(a -> !a.startedAt().isBefore(from))
                .sorted(Comparator.comparing(ProviderActivity::startedAt).reversed())
                .map(MockStravaProvider::summary)
                .toList();
    }

    @Override
    public Optional<ProviderActivity> fetchActivity(String accessToken, String activityId) {
        return Optional.ofNullable(store(athleteFor(accessToken)).get(activityId));
    }

    private String athleteFor(String accessToken) {
        String athlete = accessTokens.get(accessToken);
        if (athlete == null) {
            throw new ProviderCallException(ProviderCallException.Kind.UNAUTHORIZED,
                    "Strava refused FitLink's access.");
        }
        return athlete;
    }

    /** The list endpoint's shape: no calories, no description. */
    private static ProviderActivity summary(ProviderActivity a) {
        return new ProviderActivity(a.providerActivityId(), a.name(), a.type(), a.startedAt(),
                a.movingTimeSeconds(), a.elapsedTimeSeconds(), a.distanceMeters(), a.elevationGainMeters(),
                a.averageSpeedMps(), a.maxSpeedMps(), a.averageHeartRate(), a.maxHeartRate(),
                null, a.startLatitude(), a.startLongitude(), a.endLatitude(), a.endLongitude(),
                a.routePolyline(), null, a.ownerAthleteId());
    }

    // ── Simulation (MockStravaController) ────────────────────────────────────

    /** Forgets every athlete, token and change — for tests, whose database
     *  is truncated (and user ids reused) between cases. */
    public void reset() {
        activities.clear();
        accessTokens.clear();
        refreshTokens.clear();
    }

    public String athleteIdForUser(Long userId) {
        return String.valueOf(ATHLETE_BASE + userId);
    }

    public List<ProviderActivity> listAll(String athlete) {
        return new ArrayList<>(store(athlete).values());
    }

    /** A new run, recorded just now. */
    public ProviderActivity addRun(String athlete) {
        String id = String.valueOf(nextActivityId.incrementAndGet());
        ProviderActivity run = run(athlete, id, "Evening Run", "Run", LocalDateTime.now().withNano(0).minusMinutes(40),
                6_020, 2_065, 31, 152, 169, 431, "Easy pace along the Corniche.", true);
        store(athlete).put(id, run);
        return run;
    }

    /** The athlete renamed the run and corrected its distance. */
    public Optional<ProviderActivity> updateRun(String athlete, String activityId) {
        Map<String, ProviderActivity> runs = store(athlete);
        ProviderActivity a = runs.get(activityId);
        if (a == null) return Optional.empty();
        double distance = (a.distanceMeters() == null ? 5_000 : a.distanceMeters()) + 250;
        int moving = a.movingTimeSeconds() == null ? 1_800 : a.movingTimeSeconds();
        ProviderActivity edited = new ProviderActivity(a.providerActivityId(), a.name() + " (edited)", a.type(),
                a.startedAt(), moving, a.elapsedTimeSeconds(), distance, a.elevationGainMeters(),
                distance / moving, a.maxSpeedMps(), a.averageHeartRate(), a.maxHeartRate(), a.calories(),
                a.startLatitude(), a.startLongitude(), a.endLatitude(), a.endLongitude(),
                a.routePolyline(), a.description(), a.ownerAthleteId());
        runs.put(activityId, edited);
        return Optional.of(edited);
    }

    public boolean deleteRun(String athlete, String activityId) {
        return store(athlete).remove(activityId) != null;
    }

    private Map<String, ProviderActivity> store(String athlete) {
        return activities.computeIfAbsent(athlete, MockStravaProvider::seed);
    }

    /** The same eight activities for every athlete, ids unique per athlete. */
    private static Map<String, ProviderActivity> seed(String athlete) {
        LocalDate today = LocalDate.now();
        // "1" first: the ids go into webhook JSON as numbers, which may not
        // start with a zero.
        String p = "1" + athlete.substring(Math.max(0, athlete.length() - 5));
        Map<String, ProviderActivity> m = new LinkedHashMap<>();
        List<ProviderActivity> list = List.of(
                run(athlete, p + "001", "Morning Run", "Run", at(today.minusDays(1), 6, 30),
                        5_240, 1_721, 42, 158, 174, 362, "Felt strong today.", true),
                run(athlete, p + "002", "Corniche Tempo", "Run", at(today.minusDays(3), 18, 15),
                        8_100, 2_490, 18, 166, 181, 598, null, true),
                run(athlete, p + "003", "Treadmill Intervals", "VirtualRun", at(today.minusDays(6), 20, 0),
                        6_000, 1_860, 0, 161, 183, 455, "6 x 800 m.", false),
                run(athlete, p + "004", "Montaza Trail", "TrailRun", at(today.minusDays(10), 7, 5),
                        10_400, 3_905, 96, 149, 170, 702, null, true),
                ride(athlete, p + "005", "Evening Ride", at(today.minusDays(12), 17, 40)),
                run(athlete, p + "006", "Recovery Jog", "Run", at(today.minusDays(17), 6, 45),
                        4_020, 1_560, 12, 138, 150, 260, null, true),
                run(athlete, p + "007", "Long Run", "Run", at(today.minusDays(24), 6, 0),
                        15_300, 5_520, 64, 152, 171, 1_040, "Half marathon prep.", true),
                run(athlete, p + "008", "Old Winter Run", "Run", at(today.minusDays(400), 7, 0),
                        7_000, 2_380, 20, 150, 165, 480, null, true));
        list.forEach(a -> m.put(a.providerActivityId(), a));
        return new ConcurrentHashMap<>(m);
    }

    private static LocalDateTime at(LocalDate day, int hour, int minute) {
        return day.atTime(LocalTime.of(hour, minute));
    }

    private static ProviderActivity run(String athlete, String id, String name, String type, LocalDateTime start,
                                        double meters, int movingSeconds, double elevation,
                                        double avgHr, double maxHr, double calories, String description,
                                        boolean gps) {
        double[][] route = gps ? corniche(meters) : null;
        return new ProviderActivity(id, name, type, start, movingSeconds, movingSeconds + 95, meters,
                elevation, meters / movingSeconds, meters / movingSeconds * 1.32, avgHr, maxHr, calories,
                gps ? route[0][0] : null, gps ? route[0][1] : null,
                gps ? route[route.length - 1][0] : null, gps ? route[route.length - 1][1] : null,
                gps ? Polyline.encode(route) : null, description, athlete);
    }

    private static ProviderActivity ride(String athlete, String id, String name, LocalDateTime start) {
        return new ProviderActivity(id, name, "Ride", start, 3_300, 3_420, 21_000.0, 55.0,
                6.36, 11.2, 131.0, 160.0, 610.0, null, null, null, null, null, null, athlete);
    }

    /** An out-and-back along the Alexandria Corniche from Stanley Bridge,
     *  long enough for the distance. Points every ~250 m. */
    private static double[][] corniche(double meters) {
        double[][] line = {
                {31.2355, 29.9478}, {31.2387, 29.9538}, {31.2411, 29.9602}, {31.2448, 29.9661},
                {31.2486, 29.9718}, {31.2520, 29.9781}, {31.2556, 29.9842}, {31.2595, 29.9899}};
        int out = (int) Math.max(2, Math.min(line.length, Math.round(meters / 2 / 700)));
        double[][] route = new double[out * 2 - 1][];
        for (int i = 0; i < out; i++) route[i] = line[i];
        for (int i = 1; i < out; i++) route[out - 1 + i] = line[out - 1 - i];
        return route;
    }

    /** Google's encoded polyline algorithm, which is what Strava sends. */
    static final class Polyline {
        private Polyline() {}

        static String encode(double[][] points) {
            StringBuilder out = new StringBuilder();
            long lastLat = 0, lastLng = 0;
            for (double[] p : points) {
                long lat = Math.round(p[0] * 1e5), lng = Math.round(p[1] * 1e5);
                write(lat - lastLat, out);
                write(lng - lastLng, out);
                lastLat = lat;
                lastLng = lng;
            }
            return out.toString();
        }

        private static void write(long v, StringBuilder out) {
            long s = v < 0 ? ~(v << 1) : v << 1;
            while (s >= 0x20) {
                out.append((char) ((0x20 | (s & 0x1f)) + 63));
                s >>= 5;
            }
            out.append((char) (s + 63));
        }
    }
}
