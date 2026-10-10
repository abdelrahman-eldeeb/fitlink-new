package com.example.fitlink.fitness.provider;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.fitness.model.FitnessProviderType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * WHOOP over HTTP — the only class in FitLink that calls api.prod.whoop.com
 * (phase_cg). Active when {@code fitlink.fitness.whoop.enabled=true}; with the
 * keys blank it is "not available on this server yet", never a broken redirect.
 *
 * <p>Written from WHOOP's published developer documentation
 * (developer.whoop.com — OAuth, API v2, webhooks), before FitLink had API
 * access. What it relies on, all documented there:
 * <ul>
 *   <li>OAuth: authorize {@code /oauth/oauth2/auth}, token
 *       {@code /oauth/oauth2/token}; {@code expires_in} seconds (≈1 h); a
 *       refresh token only with the {@code offline} scope; <b>refresh tokens
 *       rotate</b> — the old one dies on use, and of two concurrent refreshes
 *       the second fails. {@code FitnessConnectionService.freshAccessToken}
 *       serialises refreshes per connection under a row lock for that reason.</li>
 *   <li>The token response names no user, so the exchange reads
 *       {@code GET /v2/user/profile/basic} for {@code user_id}, which is what
 *       webhooks are keyed by. Only {@code user_id} is kept — not the name or
 *       e-mail it also returns.</li>
 *   <li>Data: {@code /v2/cycle}, {@code /v2/recovery}, {@code /v2/activity/sleep},
 *       {@code /v2/activity/workout}; {@code limit} ≤ 25, {@code start},
 *       {@code nextToken}; wrapper {@code {records, next_token}}.</li>
 *   <li>Revoke: {@code DELETE /v2/user/access} (204).</li>
 *   <li>Webhooks: HMAC-SHA256 with the client secret — {@link WhoopMapper}.</li>
 * </ul>
 * The JSON → FitLink mapping is {@link WhoopMapper}'s, tested on WHOOP's
 * documented samples. Verify both against one real account before launch
 * (WHOOP_ACTIVATION.md).
 */
@Component
@ConditionalOnProperty(name = "fitlink.fitness.whoop.enabled", havingValue = "true")
public class RealWhoopProvider extends AbstractOAuth2FitnessProvider implements HealthFitnessProvider {

    private static final Logger log = LoggerFactory.getLogger(RealWhoopProvider.class);

    /** WHOOP's page-size ceiling. */
    private static final int PAGE_SIZE = 25;
    /** A ceiling per collection per sync (1,000 records), so one sync cannot
     *  spend the app's whole rate limit. The default window is 30 days. */
    private static final int MAX_PAGES = 40;

    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;
    private final String scopes;
    private final String apiBaseUrl;
    private final String authorizationUrl;
    private final String tokenUrl;

    public RealWhoopProvider(RestClient fitnessProviderRestClient,
                             @Value("${fitlink.fitness.whoop.client-id:}") String clientId,
                             @Value("${fitlink.fitness.whoop.client-secret:}") String clientSecret,
                             @Value("${fitlink.fitness.whoop.redirect-uri:}") String redirectUri,
                             @Value("${fitlink.fitness.whoop.scopes}") String scopes,
                             @Value("${fitlink.fitness.whoop.api-base-url}") String apiBaseUrl,
                             @Value("${fitlink.fitness.whoop.authorization-url}") String authorizationUrl,
                             @Value("${fitlink.fitness.whoop.token-url}") String tokenUrl,
                             @Value("${fitlink.backend.base-url:http://localhost:8080}") String backendBaseUrl) {
        super(fitnessProviderRestClient);
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.redirectUri = redirectUri == null || redirectUri.isBlank()
                ? backendBaseUrl + "/api/fitness/whoop/callback" : redirectUri;
        this.scopes = scopes;
        this.apiBaseUrl = apiBaseUrl.endsWith("/") ? apiBaseUrl.substring(0, apiBaseUrl.length() - 1) : apiBaseUrl;
        this.authorizationUrl = authorizationUrl;
        this.tokenUrl = tokenUrl;
    }

    @Override
    public FitnessProviderType getType() {
        return FitnessProviderType.WHOOP;
    }

    @Override
    protected String displayName() {
        return "WHOOP";
    }

    @Override
    protected OAuth2ProviderConfig config() {
        // Scopes are space-separated (standard OAuth2) and come from one
        // property, fitlink.fitness.whoop.scopes. Credentials in the form body.
        return new OAuth2ProviderConfig(clientId, clientSecret, authorizationUrl, tokenUrl,
                redirectUri, scopes, false);
    }

    @Override
    protected ProviderTokens mapTokenResponse(Map<String, Object> body) {
        return new ProviderTokens(
                asString(body.get("access_token")),
                asString(body.get("refresh_token")),
                expiresInToTimestamp(body.get("expires_in")),
                asString(body.get("scope")),
                // Not in WHOOP's token response; filled in by exchangeCode.
                null);
    }

    /** WHOOP's refresh example sends {@code scope=offline} (keeps the refresh token coming). */
    @Override
    protected void addRefreshParameters(MultiValueMap<String, String> form) {
        form.add("scope", "offline");
    }

    /** The exchange, then the WHOOP user id webhooks are keyed by. */
    @Override
    @SuppressWarnings("unchecked")
    public ProviderTokens exchangeCode(String code) {
        ProviderTokens tokens = super.exchangeCode(code);
        if (tokens.accessToken() == null) return tokens;
        Map<String, Object> profile;
        try {
            profile = call(() -> restClient.get()
                    .uri(apiBaseUrl + "/v2/user/profile/basic")
                    .header("Authorization", "Bearer " + tokens.accessToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve().body(Map.class), "profile read");
        } catch (ProviderCallException e) {
            throw new ConflictException("Could not complete the connection to WHOOP.");
        }
        String userId = profile == null ? null : asString(profile.get("user_id"));
        return new ProviderTokens(tokens.accessToken(), tokens.refreshToken(), tokens.expiresAt(),
                tokens.scopes(), userId);
    }

    @Override
    public void revoke(String accessToken) {
        call(() -> restClient.delete()
                .uri(apiBaseUrl + "/v2/user/access")
                .header("Authorization", "Bearer " + accessToken)
                .retrieve().toBodilessEntity(), "revoke");
    }

    // ── Data ─────────────────────────────────────────────────────────────────

    @Override
    public ProviderHealth.Batch fetchHealth(String accessToken, LocalDateTime since) {
        String start = since.atZone(ZoneId.systemDefault()).toInstant().toString();
        return new ProviderHealth.Batch(
                page(accessToken, "/v2/cycle", start, WhoopMapper::cycle),
                page(accessToken, "/v2/recovery", start, WhoopMapper::recovery),
                page(accessToken, "/v2/activity/sleep", start, WhoopMapper::sleep),
                page(accessToken, "/v2/activity/workout", start, WhoopMapper::workout));
    }

    @Override
    public boolean verifyWebhookSignature(String timestamp, byte[] rawBody, String signature) {
        return WhoopMapper.signatureMatches(clientSecret, timestamp, rawBody, signature);
    }

    /** Every page of one collection from {@code start}, mapped. */
    @SuppressWarnings("unchecked")
    private <T> List<T> page(String token, String path, String start, Function<Map<String, Object>, T> map) {
        List<T> out = new ArrayList<>();
        String next = null;
        for (int i = 0; i < MAX_PAGES; i++) {
            UriComponentsBuilder uri = UriComponentsBuilder.fromUriString(apiBaseUrl + path)
                    .queryParam("limit", PAGE_SIZE)
                    .queryParam("start", start);
            if (next != null) uri.queryParam("nextToken", next);
            String url = uri.encode().build().toUriString();
            Map<String, Object> body = call(() -> restClient.get()
                    .uri(java.net.URI.create(url))
                    .header("Authorization", "Bearer " + token)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve().body(Map.class), path);
            if (body == null) throw unavailable();
            if (body.get("records") instanceof List<?> records) {
                for (Object r : records) {
                    if (r instanceof Map<?, ?> m) out.add(map.apply((Map<String, Object>) m));
                }
            }
            next = asString(body.get("next_token"));
            if (next == null || next.isBlank()) return out;
        }
        log.warn("WHOOP {} stopped at the page ceiling", path);
        return out;
    }

    private <T> T call(java.util.function.Supplier<T> request, String what) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            // Never e.getMessage(): RestClient puts the response body in it.
            log.warn("WHOOP {} failed with HTTP {}", what, status);
            if (status == HttpStatus.UNAUTHORIZED.value()) {
                throw new ProviderCallException(ProviderCallException.Kind.UNAUTHORIZED,
                        "WHOOP refused FitLink's access.");
            }
            if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
                throw new ProviderCallException(ProviderCallException.Kind.RATE_LIMITED,
                        "WHOOP is busy. Please try again in a few minutes.");
            }
            throw unavailable();
        } catch (ProviderCallException e) {
            throw e;
        } catch (Exception e) {
            log.warn("WHOOP {} failed: {}", what, e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static ProviderCallException unavailable() {
        return new ProviderCallException(ProviderCallException.Kind.UNAVAILABLE,
                "Could not reach WHOOP. Please try again.");
    }
}
