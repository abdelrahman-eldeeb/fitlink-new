package com.example.fitlink.fitness.provider;

import com.example.fitlink.fitness.model.FitnessProviderType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Strava over HTTP — the only class in FitLink that calls strava.com.
 * Active when {@code fitlink.fitness.strava.enabled=true}.
 *
 * Everything about the OAuth handshake lives in the superclass. What's
 * left here is only what is genuinely Strava's: its endpoints, its
 * comma-separated scope syntax, the shape of its token and activity JSON,
 * and its deauthorize call. Endpoints and fields are the ones in Strava's
 * API reference (developers.strava.com/docs/reference); nothing here is
 * inferred.
 */
@Component
@ConditionalOnProperty(name = "fitlink.fitness.strava.enabled", havingValue = "true")
public class RealStravaProvider extends AbstractOAuth2FitnessProvider
        implements StravaProvider {

    private static final Logger log = LoggerFactory.getLogger(RealStravaProvider.class);

    private static final String AUTHORIZE_URL   = "https://www.strava.com/oauth/authorize";
    private static final String TOKEN_URL       = "https://www.strava.com/oauth/token";
    private static final String DEAUTHORIZE_URL = "https://www.strava.com/oauth/deauthorize";
    private static final String API_BASE        = "https://www.strava.com/api/v3";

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

    /** Strava caps per_page at 200. */
    private static final int PAGE_SIZE = 100;
    /** A ceiling on one import (2,000 activities), so a runaway loop or a
     *  decade-long history cannot eat the app's whole rate limit at once. */
    private static final int MAX_PAGES = 20;

    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;

    public RealStravaProvider(RestClient fitnessProviderRestClient,
                              @Value("${fitlink.fitness.strava.client-id:}") String clientId,
                              @Value("${fitlink.fitness.strava.client-secret:}") String clientSecret,
                              @Value("${fitlink.fitness.strava.redirect-uri:}") String redirectUri,
                              @Value("${fitlink.backend.base-url:http://localhost:8080}") String backendBaseUrl) {
        super(fitnessProviderRestClient);
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.redirectUri = redirectUri == null || redirectUri.isBlank()
                ? backendBaseUrl + "/api/fitness/strava/callback"
                : redirectUri;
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

    /** GET /athlete/activities?after=…&page=…&per_page=… until a short page. */
    @Override
    @SuppressWarnings("unchecked")
    public List<ProviderActivity> fetchActivities(String accessToken, LocalDate since) {
        long after = since.atStartOfDay(ZoneId.systemDefault()).toEpochSecond();
        List<ProviderActivity> all = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            int p = page;
            List<Map<String, Object>> raw = call(() -> restClient.get()
                    .uri(API_BASE + "/athlete/activities?after={after}&page={page}&per_page={perPage}",
                            after, p, PAGE_SIZE)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .body(List.class), "list activities");
            if (raw == null || raw.isEmpty()) break;
            raw.stream().map(this::toActivity).forEach(all::add);
            if (raw.size() < PAGE_SIZE) break;
        }
        return all;
    }

    /** GET /activities/{id} — the detailed activity. */
    @Override
    @SuppressWarnings("unchecked")
    public Optional<ProviderActivity> fetchActivity(String accessToken, String activityId) {
        try {
            Map<String, Object> raw = call(() -> restClient.get()
                    .uri(API_BASE + "/activities/{id}", activityId)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .body(Map.class), "get activity");
            return Optional.ofNullable(raw).map(this::toActivity);
        } catch (NotFound e) {
            return Optional.empty();
        }
    }

    /** POST /oauth/deauthorize with the access token. */
    @Override
    public void revoke(String accessToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("access_token", accessToken);
        try {
            restClient.post().uri(DEAUTHORIZE_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().toBodilessEntity();
        } catch (Exception e) {
            // Logged without the exception message: it can carry the form.
            log.warn("Strava deauthorize failed; local tokens are deleted regardless");
        }
    }

    /** Thrown inside {@link #call} for a 404 only, so fetchActivity can turn
     *  it into "gone" while every other caller sees UNAVAILABLE. */
    private static final class NotFound extends RuntimeException {
        NotFound() { super(null, null, false, false); }
    }

    private <T> T call(java.util.function.Supplier<T> request, String what) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            HttpStatusCode status = e.getStatusCode();
            // Never e.getMessage(): RestClient puts the response body in it.
            log.warn("Strava {} failed with HTTP {}", what, status.value());
            if (status.value() == HttpStatus.NOT_FOUND.value()) throw new NotFound();
            if (status.value() == HttpStatus.UNAUTHORIZED.value()) {
                throw new ProviderCallException(ProviderCallException.Kind.UNAUTHORIZED,
                        "Strava refused FitLink's access.");
            }
            if (status.value() == HttpStatus.TOO_MANY_REQUESTS.value()) {
                throw new ProviderCallException(ProviderCallException.Kind.RATE_LIMITED,
                        "Strava is busy. Please try again in a few minutes.");
            }
            throw unavailable();
        } catch (ProviderCallException | NotFound e) {
            throw e;
        } catch (Exception e) {
            // Timeouts and connection failures.
            log.warn("Strava {} failed: {}", what, e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static ProviderCallException unavailable() {
        return new ProviderCallException(ProviderCallException.Kind.UNAVAILABLE,
                "Could not reach Strava. Please try again.");
    }

    private ProviderActivity toActivity(Map<String, Object> a) {
        double[] start = latLng(a.get("start_latlng"));
        double[] end = latLng(a.get("end_latlng"));
        String polyline = null;
        if (a.get("map") instanceof Map<?, ?> map) {
            polyline = asString(map.get("summary_polyline"));
            if (polyline != null && polyline.isBlank()) polyline = null;
        }
        String description = asString(a.get("description"));
        String owner = a.get("athlete") instanceof Map<?, ?> athlete ? asString(athlete.get("id")) : null;
        return new ProviderActivity(
                asString(a.get("id")),
                asString(a.get("name")),
                // `sport_type` is the newer, finer-grained field ("TrailRun"
                // vs just "Run"); `type` is the legacy one, kept as a
                // fallback for activities recorded before Strava added it.
                asString(a.get("sport_type") != null ? a.get("sport_type") : a.get("type")),
                parseStravaDate(asString(a.get("start_date"))),
                asInt(a.get("moving_time")),
                asInt(a.get("elapsed_time")),
                asDouble(a.get("distance")),
                asDouble(a.get("total_elevation_gain")),
                asDouble(a.get("average_speed")),
                asDouble(a.get("max_speed")),
                asDouble(a.get("average_heartrate")),
                asDouble(a.get("max_heartrate")),
                asDouble(a.get("calories")),
                start == null ? null : start[0], start == null ? null : start[1],
                end == null ? null : end[0], end == null ? null : end[1],
                polyline,
                description == null || description.isBlank() ? null : description,
                owner);
    }

    /** Strava sends [lat, lng], or [] when the activity has no GPS. */
    private double[] latLng(Object v) {
        if (v instanceof List<?> list && list.size() == 2
                && list.get(0) instanceof Number lat && list.get(1) instanceof Number lng) {
            return new double[]{lat.doubleValue(), lng.doubleValue()};
        }
        return null;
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
