package com.example.fitlink.fitness.provider;

import com.example.fitlink.common.exception.ConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;

/**
 * The entire OAuth2 authorization-code flow, written once.
 *
 * Strava, Fitbit and Garmin all speak the same protocol here: send the
 * user to an authorize URL, receive a code, POST it to a token endpoint,
 * later POST a refresh_token to the same endpoint. Everything that
 * differs between them — endpoint URLs, scope strings, whether the
 * client credentials go in the body or an Authorization header, and how
 * the JSON names its fields — is expressed as configuration or a small
 * override, not as a third copy of this method.
 *
 * A new provider therefore supplies a config record and a token-response
 * mapping. It does not touch this class, and it cannot get the shared
 * parts wrong because it does not restate them.
 */
public abstract class AbstractOAuth2FitnessProvider implements FitnessProvider {

    private static final Logger log =
            LoggerFactory.getLogger(AbstractOAuth2FitnessProvider.class);

    protected final RestClient restClient;

    protected AbstractOAuth2FitnessProvider(RestClient restClient) {
        this.restClient = restClient;
    }

    // ── Supplied by each provider ─────────────────────────────────────────────

    /** Endpoints, credentials and scopes for this provider. */
    protected abstract OAuth2ProviderConfig config();

    /**
     * Translates the provider's token JSON into our shape. This is the
     * one genuinely per-provider piece: Strava sends `expires_at` as a
     * unix timestamp and nests the athlete id, Fitbit sends `expires_in`
     * seconds and a flat `user_id`.
     */
    protected abstract ProviderTokens mapTokenResponse(Map<String, Object> body);

    // ── Shared implementation ─────────────────────────────────────────────────

    @Override
    public boolean isConfigured() {
        OAuth2ProviderConfig c = config();
        return c.clientId() != null && !c.clientId().isBlank()
                && c.clientSecret() != null && !c.clientSecret().isBlank();
    }

    @Override
    public String buildAuthorizationUrl(String state) {
        requireConfigured();
        OAuth2ProviderConfig c = config();
        /*
         * Each value is form-urlencoded explicitly, then build(true)
         * tells Spring they already are so it does not encode twice.
         *
         * Neither of the obvious shortcuts works. build(true) alone
         * leaves everything raw. build().encode() looks right but does
         * NOT touch ":" or "/" — RFC 3986 permits both inside a query
         * component — so redirect_uri would go out as
         * "http://localhost:8080/..." unencoded. OAuth2 (RFC 6749 §3.1)
         * requires these parameters to be form-encoded, and providers
         * string-compare redirect_uri, so this is not merely cosmetic:
         * any value containing "&" or "=" would corrupt the query.
         */
        return UriComponentsBuilder.fromUriString(c.authorizationUrl())
                .queryParam("client_id", enc(c.clientId()))
                .queryParam("redirect_uri", enc(c.redirectUri()))
                .queryParam("response_type", "code")
                // Separator differs by provider — Strava commas, Fitbit
                // spaces — and both survive this untouched-by-provider.
                .queryParam("scope", enc(c.scopes()))
                .queryParam("state", enc(state))
                .build(true)
                .toUriString();
    }

    /** Form-urlencoding, as OAuth2 specifies for these parameters. */
    private String enc(String value) {
        return value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    @Override
    public ProviderTokens exchangeCode(String code) {
        requireConfigured();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", config().redirectUri());
        return postToken(form, "authorization code exchange");
    }

    @Override
    public ProviderTokens refreshTokens(String refreshToken) {
        requireConfigured();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        addRefreshParameters(form);
        try {
            return postToken(form, "token refresh");
        } catch (RefusedGrant e) {
            // 400/401 from the token endpoint: the refresh token was refused
            // (revoked by the user, or expired). The one answer that proves
            // the grant is gone.
            throw new ProviderCallException(ProviderCallException.Kind.UNAUTHORIZED,
                    "The provider refused the refresh token.");
        } catch (ConflictException e) {
            // Timeouts, 5xx, 429: the grant may be fine — never treat as revoked.
            throw new ProviderCallException(ProviderCallException.Kind.UNAVAILABLE, providerFailureMessage());
        }
    }

    /** Extra fields a provider wants on a refresh (WHOOP: {@code scope=offline}). */
    protected void addRefreshParameters(MultiValueMap<String, String> form) {}

    /** A 400/401 from the token endpoint, told apart from an outage. */
    private static final class RefusedGrant extends ConflictException {
        RefusedGrant(String message) { super(message); }
    }

    /**
     * The single HTTP call both flows share.
     *
     * @param what only ever used in a log line — never in the response
     *        to the user, who gets the same message either way.
     */
    @SuppressWarnings("unchecked")
    private ProviderTokens postToken(MultiValueMap<String, String> form, String what) {
        OAuth2ProviderConfig c = config();

        RestClient.RequestBodySpec request = restClient.post()
                .uri(c.tokenUrl())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON);

        if (c.useBasicAuthForToken()) {
            // Fitbit requires the client credentials as HTTP Basic
            // rather than in the form body; Strava wants them in the
            // body. Both are legal OAuth2, hence the switch.
            String basic = java.util.Base64.getEncoder().encodeToString(
                    (c.clientId() + ":" + c.clientSecret()).getBytes(StandardCharsets.UTF_8));
            request = request.header("Authorization", "Basic " + basic);
        } else {
            form.add("client_id", c.clientId());
            form.add("client_secret", c.clientSecret());
        }

        try {
            Map<String, Object> body = request.body(form).retrieve().body(Map.class);
            if (body == null) {
                throw new ConflictException(providerFailureMessage());
            }
            return mapTokenResponse(body);
        } catch (ConflictException e) {
            throw e;
        } catch (org.springframework.web.client.RestClientResponseException e) {
            int status = e.getStatusCode().value();
            log.warn("{} failed for provider {} with HTTP {}", what, getType(), status);
            if (status == 400 || status == 401) throw new RefusedGrant(providerFailureMessage());
            throw new ConflictException(providerFailureMessage());
        } catch (Exception e) {
            /*
             * Logs the provider and the operation, never the form —
             * which holds the client secret and, on a refresh, a live
             * refresh token. e.getMessage() is deliberately excluded for
             * the same reason: RestClient puts the response body in it,
             * and a provider that echoes the submitted parameters back
             * in an error would otherwise write our secret to the log.
             */
            log.warn("{} failed for provider {}", what, getType());
            throw new ConflictException(providerFailureMessage());
        }
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new ConflictException(displayName() + " is not available on this server yet.");
        }
    }

    private String providerFailureMessage() {
        return "Could not reach " + displayName() + ". Please try again.";
    }

    /** "Strava", not "STRAVA" — this reaches users. */
    protected String displayName() {
        String n = getType().name();
        return n.charAt(0) + n.substring(1).toLowerCase();
    }

    // ── Helpers for subclasses ────────────────────────────────────────────────

    /** Providers that report `expires_in` seconds (Fitbit, Garmin). */
    protected LocalDateTime expiresInToTimestamp(Object expiresIn) {
        long seconds = expiresIn instanceof Number n ? n.longValue() : 0L;
        return LocalDateTime.now().plusSeconds(seconds);
    }

    /** Providers that report `expires_at` as a unix timestamp (Strava). */
    protected LocalDateTime epochSecondsToTimestamp(Object epochSeconds) {
        long epoch = epochSeconds instanceof Number n ? n.longValue() : 0L;
        return LocalDateTime.ofInstant(Instant.ofEpochSecond(epoch), ZoneId.systemDefault());
    }

    protected String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
