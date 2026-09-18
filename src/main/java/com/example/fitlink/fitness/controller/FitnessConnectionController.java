package com.example.fitlink.fitness.controller;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.util.RateLimiter;
import com.example.fitlink.fitness.dto.FitnessDtos.ActivityResponse;
import com.example.fitlink.fitness.dto.FitnessDtos.ConnectStartResponse;
import com.example.fitlink.fitness.dto.FitnessDtos.ConnectionResponse;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.service.FitnessConnectionService;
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
import java.time.LocalDate;
import java.util.List;

/**
 * Connecting and disconnecting fitness data sources.
 *
 * SCOPE CAVEAT, stated plainly: this app has no server-side session —
 * SecurityConfig is still permitAll and every endpoint takes a userId
 * the way the rest of the app does. So `userId` here is asserted by the
 * caller, exactly like every other endpoint in this codebase. What the
 * OAuth `state` guarantees is narrower but still worth having: a
 * CALLBACK cannot be aimed at a different user than the one who started
 * the flow, and cannot be replayed. Real endpoint authorization remains
 * a prerequisite before this ships — it is the app-wide gap noted in
 * SecurityConfig, and it bites harder here because activity data is
 * involved.
 */
@RestController
@RequestMapping("/api/fitness")
@RequiredArgsConstructor
public class FitnessConnectionController {

    /** What My Runs shows without being asked, and the most it will fetch. */
    private static final int DEFAULT_ACTIVITY_DAYS = 30;
    private static final int MAX_ACTIVITY_DAYS = 365;

    private final FitnessConnectionService connectionService;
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
     * with a redirect back into the app rather than JSON — nobody is
     * reading this response programmatically.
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
        // by source address. A forged callback is cheap to send and
        // costs us a state lookup and possibly a provider call.
        limit("fitness:callback:" + clientIp(request), 30, Duration.ofMinutes(5));

        FitnessProviderType type = parseProvider(provider);

        // The user declined consent at the provider. Expected, not a fault.
        if (error != null && !error.isBlank()) {
            return redirect(type, "declined");
        }

        try {
            connectionService.completeConnect(type, code, state);
            return redirect(type, "connected");
        } catch (RuntimeException e) {
            // Covers a replayed or tampered state, an expired one, and a
            // provider that refused the code. The app shows a retry
            // prompt; the specifics are in the server log, not the URL.
            return redirect(type, "failed");
        }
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
     * My Runs. The client's recorded workouts, newest first.
     *
     * <h2>Why this is rate-limited harder than the rest</h2>
     * Every call is a round trip to Strava against the user's own quota, not
     * ours — nothing is cached and nothing is stored (see
     * {@code FitnessConnectionService.listActivities} for why). A screen that
     * refetches on every focus would burn a user's provider quota on their
     * behalf, and they would have no way to see that happening. Twenty views in
     * five minutes is far more than anyone reads and far less than a loop.
     *
     * <h2>The window</h2>
     * {@code days} defaults to 30 and is clamped to [1, 365]. Unclamped it is a
     * request-shaped way to ask Strava for someone's entire history on every
     * page load. A year is past what any "recent runs" list is for; someone who
     * wants their whole archive has Strava.
     */
    @GetMapping("/{provider}/activities")
    public ResponseEntity<List<ActivityResponse>> activities(
            @PathVariable String provider,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Integer days,
            HttpServletRequest request) {
        Long ownerId = sessionOwnership.requireOwnUserId(userId);
        limit("fitness:activities:" + ownerId, 20, Duration.ofMinutes(5));

        int window = days == null ? DEFAULT_ACTIVITY_DAYS
                : Math.clamp(days, 1, MAX_ACTIVITY_DAYS);
        return ResponseEntity.ok(connectionService.listActivities(
                ownerId, parseProvider(provider), LocalDate.now().minusDays(window)));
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
    private ResponseEntity<Void> redirect(FitnessProviderType provider, String status) {
        URI target = UriComponentsBuilder.fromUriString(frontendBaseUrl)
                .path("/client/health")
                .queryParam("provider", provider.name())
                .queryParam("status", status)
                .build().toUri();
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
