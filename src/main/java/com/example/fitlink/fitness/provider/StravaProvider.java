package com.example.fitlink.fitness.provider;

import com.example.fitlink.fitness.model.FitnessProviderType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/**
 * Strava — the ACTIVITY provider, feeding the client's "My Runs".
 *
 * Everything about the OAuth handshake lives in the superclass. What's
 * left here is only what is genuinely Strava's: its endpoints, its
 * comma-separated scope syntax, the shape of its token JSON, and its
 * activities endpoint.
 */
@Component
public class StravaProvider extends AbstractOAuth2FitnessProvider
        implements ActivityFitnessProvider {

    private static final Logger log = LoggerFactory.getLogger(StravaProvider.class);

    private static final String AUTHORIZE_URL = "https://www.strava.com/oauth/authorize";
    private static final String TOKEN_URL     = "https://www.strava.com/oauth/token";
    private static final String API_BASE      = "https://www.strava.com/api/v3";

    /**
     * COMMA-separated, which is Strava's own syntax — OAuth2 specifies
     * spaces and most providers use them, but Strava rejects a
     * space-separated list. This is exactly the kind of per-provider
     * quirk the config record exists to hold.
     *
     * `activity:read_all` rather than `activity:read` so that activities
     * the athlete marked private are included; a run hidden from
     * Strava's public feed is still the user's own run, and they
     * connected the account in order to see it here.
     */
    private static final String SCOPES = "read,activity:read_all";

    /** Strava caps per_page at 200; 100 keeps responses small while
     *  still covering an active user's week in one call. */
    private static final int PAGE_SIZE = 100;

    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;

    public StravaProvider(RestClient fitnessProviderRestClient,
                          @Value("${fitlink.fitness.strava.client-id:}") String clientId,
                          @Value("${fitlink.fitness.strava.client-secret:}") String clientSecret,
                          @Value("${fitlink.backend.base-url:http://localhost:8080}") String backendBaseUrl) {
        super(fitnessProviderRestClient);
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.redirectUri = backendBaseUrl + "/api/fitness/strava/callback";
    }

    @Override
    public FitnessProviderType getType() {
        return FitnessProviderType.STRAVA;
    }

    @Override
    protected OAuth2ProviderConfig config() {
        return new OAuth2ProviderConfig(
                clientId, clientSecret,
                AUTHORIZE_URL, TOKEN_URL, redirectUri, SCOPES,
                // Strava wants client_id/client_secret in the form body.
                false);
    }

    @Override
    protected ProviderTokens mapTokenResponse(Map<String, Object> body) {
        // Strava nests the athlete on the initial exchange and omits it
        // entirely on a refresh — hence the null-tolerant read rather
        // than a cast.
        String athleteId = null;
        if (body.get("athlete") instanceof Map<?, ?> athlete) {
            athleteId = asString(athlete.get("id"));
        }
        return new ProviderTokens(
                asString(body.get("access_token")),
                asString(body.get("refresh_token")),
                // Strava reports absolute unix `expires_at`, not `expires_in`.
                epochSecondsToTimestamp(body.get("expires_at")),
                asString(body.get("scope")),
                athleteId);
    }

    // ── Activities ────────────────────────────────────────────────────────────

    @Override
    @SuppressWarnings("unchecked")
    public List<ProviderActivity> fetchActivities(String accessToken, LocalDate since) {
        long after = since.atStartOfDay(ZoneId.systemDefault()).toEpochSecond();
        try {
            List<Map<String, Object>> raw = restClient.get()
                    .uri(API_BASE + "/athlete/activities?after={after}&per_page={perPage}",
                            after, PAGE_SIZE)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .body(List.class);

            if (raw == null) return List.of();
            return raw.stream().map(this::toActivity).toList();
        } catch (Exception e) {
            // The token is refreshed before we get here, so a failure at
            // this point is Strava being unavailable or rate-limiting us
            // — not a credential problem, and not something to mark the
            // connection dead over.
            log.warn("Failed to fetch Strava activities");
            return List.of();
        }
    }

    private ProviderActivity toActivity(Map<String, Object> a) {
        return new ProviderActivity(
                asString(a.get("id")),
                asString(a.get("name")),
                // `sport_type` is the newer, finer-grained field ("TrailRun"
                // vs just "Run"); `type` is the legacy one, kept as a
                // fallback for activities recorded before Strava added it.
                asString(a.get("sport_type") != null ? a.get("sport_type") : a.get("type")),
                parseStravaDate(asString(a.get("start_date"))),
                asInt(a.get("moving_time")),
                asDouble(a.get("distance")),
                asDouble(a.get("total_elevation_gain")),
                asDouble(a.get("average_heartrate")));
    }

    /** Strava sends ISO-8601 UTC ("2026-08-22T06:14:03Z"). Converted to
     *  local time so a run shows at the hour the user actually ran. */
    private LocalDateTime parseStravaDate(String value) {
        if (value == null) return null;
        try {
            return OffsetDateTime.parse(value)
                    .atZoneSameInstant(ZoneId.systemDefault())
                    .toLocalDateTime();
        } catch (DateTimeParseException e) {
            // One unparseable date should not lose the whole list.
            return null;
        }
    }

    private Integer asInt(Object v) {
        return v instanceof Number n ? n.intValue() : null;
    }

    private Double asDouble(Object v) {
        return v instanceof Number n ? n.doubleValue() : null;
    }
}
