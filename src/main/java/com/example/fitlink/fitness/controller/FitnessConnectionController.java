package com.example.fitlink.fitness.controller;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.util.RateLimiter;
import com.example.fitlink.fitness.dto.FitnessDtos.ConnectStartResponse;
import com.example.fitlink.fitness.dto.FitnessDtos.ConnectionResponse;
import com.example.fitlink.fitness.dto.FitnessDtos.SyncResponse;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.service.AccountAlreadyLinkedException;
import com.example.fitlink.fitness.service.FitnessConnectionService;
import com.example.fitlink.fitness.service.StravaSyncService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Connecting and disconnecting fitness data sources.
 *
 * Every endpoint but the callback is the signed-in client's own:
 * {@code userId} is optional and pinned to the session by
 * {@code requireOwnUserId}. The callback is public (the provider redirects
 * a browser to it) and is bound to its user by the single-use OAuth state.
 * Runs are read through {@code RunController}; Strava's push events arrive
 * at {@code StravaWebhookController}.
 */
@RestController
@RequestMapping("/api/fitness")
@RequiredArgsConstructor
public class FitnessConnectionController {

    private final FitnessConnectionService connectionService;
    private final StravaSyncService syncService;
    private final com.example.fitlink.fitness.service.HealthSyncService healthSyncService;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;
    private final RateLimiter rateLimiter;

    /** Where to send the browser after a callback. Non-secret, so it
     *  lives in the committed application.properties with a dev default. */
    @Value("${fitlink.frontend.base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    /**
     * Starts a connect. Returns the URL rather than redirecting, so the
     * SPA decides how to navigate (and can open it in a popup).
     */
    @PostMapping("/{provider}/connect")
    public ResponseEntity<ConnectStartResponse> startConnect(
            @PathVariable String provider,
            @RequestParam(required = false) Long userId,
            HttpServletRequest request) {
        // Binds an OAuth state to an account, so an unpinned userId let a
        // caller start a connect against somebody else's account entirely.
        userId = sessionOwnership.requireOwnUserId(userId);

        // Cheap for us, but each call writes an oauth_states row and
        // invites a provider round trip — so it is worth a ceiling.
        limit("fitness:connect:" + userId + ":" + clientIp(request), 10, Duration.ofMinutes(5));

        String url = connectionService.startConnect(userId, parseProvider(provider));
        return ResponseEntity.ok(new ConnectStartResponse(url));
    }

    /**
     * The provider redirects the user's BROWSER here, so this answers
     * with a redirect back into the app rather than JSON.
     *
     * <h2>It does not complete the connection</h2>
     * This endpoint has no session (the provider sends the browser, not the
     * app), so it cannot tell whose browser arrived. Completing here bound the
     * Strava account to whoever STARTED the flow — so someone could send
     * another person their own consent link and receive that person's runs
     * and routes (security review 2026-10-07, F1). Instead the code and state
     * go back to the app, and the signed-in app completes them with
     * {@code POST /{provider}/complete}, which requires the state to belong
     * to the session's own user.
     *
     * Errors are carried as a query flag rather than surfaced as an HTTP
     * error page: a raw 409 at a URL the user never typed is not
     * something they can act on.
     */
    @GetMapping("/{provider}/callback")
    public ResponseEntity<Void> callback(
            @PathVariable String provider,
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            HttpServletRequest request) {

        // Unauthenticated and publicly reachable, so it is rate-limited
        // by source address.
        limit("fitness:callback:" + clientIp(request), 30, Duration.ofMinutes(5));

        FitnessProviderType type = parseProvider(provider);

        // The user declined consent at the provider. Expected, not a fault.
        if (error != null && !error.isBlank()) {
            return redirect(type, "declined", null, null);
        }
        if (code == null || code.isBlank() || state == null || state.isBlank()
                || code.length() > 512 || state.length() > 512) {
            return redirect(type, "failed", null, null);
        }
        return redirect(type, "authorized", code, state);
    }

    /**
     * Completes a connect for the signed-in client: the state must be one
     * this same user started. Then the initial import runs, so My Runs (or,
     * for WHOOP, My Health) opens on the client's data. An import failure is recorded on the connection
     * and does not undo the connect; "Sync now" retries it.
     */
    @PostMapping("/{provider}/complete")
    public ResponseEntity<Map<String, String>> complete(@PathVariable String provider,
                                                       @RequestBody Map<String, String> body,
                                                       @RequestParam(required = false) Long userId) {
        Long ownerId = sessionOwnership.requireOwnUserId(userId);
        limit("fitness:complete:" + ownerId, 10, Duration.ofMinutes(5));
        FitnessProviderType type = parseProvider(provider);
        String result;
        try {
            connectionService.completeConnect(type, body.get("code"), body.get("state"), ownerId);
            if (type == FitnessProviderType.STRAVA) syncService.syncQuietly(ownerId);
            // The first WHOOP import, so My Health opens on the client's data.
            if (type == FitnessProviderType.WHOOP) healthSyncService.syncQuietly(ownerId);
            result = "connected";
        } catch (AccountAlreadyLinkedException e) {
            result = "taken";
        } catch (RuntimeException e) {
            // A replayed, expired, foreign or tampered state, or a provider
            // that refused the code. Specifics stay in the server log.
            result = "failed";
        }
        return ResponseEntity.ok(Map.of("status", result));
    }

    /** The account came from a query parameter, so the guard — which reads
     *  path variables only — never saw it, and anyone signed in could list
     *  another account's linked providers. */
    @GetMapping("/connections")
    public ResponseEntity<List<ConnectionResponse>> listConnections(
            @RequestParam(required = false) Long userId) {
        return ResponseEntity.ok(connectionService.listConnections(
                sessionOwnership.requireOwnUserId(userId)));
    }

    /** Worse than listing: this severed somebody else's connection. The
     *  {provider} path variable names a provider, not an owner, so there was
     *  nothing for the guard to pin. */
    @DeleteMapping("/{provider}")
    public ResponseEntity<Void> disconnect(@PathVariable String provider,
                                           @RequestParam(required = false) Long userId) {
        connectionService.disconnect(sessionOwnership.requireOwnUserId(userId), parseProvider(provider));
        return ResponseEntity.noContent().build();
    }

    /**
     * "Sync now" in My Runs: imports the caller's Strava runs into FitLink.
     *
     * <p>Rate-limited because each pass reads Strava against the app's shared
     * quota (100 requests per 15 minutes for a new Strava app); webhooks keep
     * runs current without anyone pressing this.
     */
    @PostMapping("/strava/sync")
    public ResponseEntity<SyncResponse> sync(@RequestParam(required = false) Long userId) {
        Long ownerId = sessionOwnership.requireOwnUserId(userId);
        limit("fitness:sync:" + ownerId, 6, Duration.ofMinutes(15));
        return ResponseEntity.ok(syncService.sync(ownerId));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /**
     * Back into the app after the provider's consent screen.
     *
     * <p>Lands on My Progress, which is where My Runs lives — not on a page
     * dedicated to connections. This used to point at {@code /client/connections},
     * a route the frontend never had: the redirect was written before there was
     * any UI at all, so every completed Strava connect ended on the app's
     * not-found page (HANDOFF §0.2c 1). The status flag is read once by
     * {@code MyRuns} and stripped from the URL.
     */
    private ResponseEntity<Void> redirect(FitnessProviderType provider, String status,
                                          String code, String state) {
        UriComponentsBuilder b = UriComponentsBuilder.fromUriString(frontendBaseUrl)
                .path("/client/health")
                .queryParam("provider", provider.name())
                .queryParam("status", status);
        if (code != null) b.queryParam("code", code).queryParam("state", state);
        URI target = b.encode().build().toUri();
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, target.toString())
                .build();
    }

    /** Accepts "strava" or "STRAVA" from the path; anything else is a
     *  404-shaped answer rather than a 500 from valueOf(). */
    private FitnessProviderType parseProvider(String raw) {
        try {
            return FitnessProviderType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BadRequestException("Unknown fitness provider: " + raw);
        }
    }

    /**
     * 429, not 409.
     *
     * <p>Found while sorting §0.2a 7: this is a rate limiter, and it was
     * answering "conflict". `TooManyRequestsException` already existed and
     * `GlobalExceptionHandler` already maps it, with a comment saying a
     * limiter's refusal must never be mistaken for the failure it was
     * protecting against — this was the one caller not using it. A client
     * backing off on 429 saw a 409 and had no reason to wait.
     */
    private void limit(String key, int max, Duration window) {
        if (!rateLimiter.tryAcquire(key, max, window)) {
            throw new com.example.fitlink.common.exception.TooManyRequestsException(
                    "Too many attempts. Please wait a moment and try again.");
        }
    }

    /**
     * Behind a proxy the socket address is the proxy's, so
     * X-Forwarded-For is preferred when present.
     *
     * Worth being honest about: that header is client-supplied and
     * trivially spoofable unless a trusted proxy overwrites it. It is
     * used here only to bucket rate limits, never for authorization, so
     * the worst a spoofer achieves is evading their own limit — the same
     * position they would be in with no limit at all.
     */
    private String clientIp(HttpServletRequest request) {
        // Not the leftmost X-Forwarded-For entry: that one is whatever the
        // client wrote, so a limiter keyed on it could be dodged per request
        // (audit 2026-09-18, FL-18). In production Tomcat's RemoteIpValve
        // (server.tomcat.remoteip.*) resolves the real client from the headers
        // its trusted proxy appended and puts it here.
        return request.getRemoteAddr();
    }
}
