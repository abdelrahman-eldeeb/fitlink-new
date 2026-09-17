package com.example.fitlink.qr.service;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Caps how fast anyone can present credentials.
 *
 * <p>Three separate buckets, because they stop three different things. Per-token
 * stops one photographed code being hammered until a race slips through.
 * Per-scanner stops a compromised staff account working through a stolen batch.
 * Per-address stops a script that has neither, guessing.
 *
 * <p>A sliding window rather than a fixed one: fixed windows let twice the quota
 * through across a boundary, which is precisely the burst this is meant to stop.
 *
 * <p><b>Known limit — this is per-instance.</b> The counters live in this JVM's
 * heap, so two backend instances behind a load balancer each allow the full
 * quota and a restart forgets everything. That is honest for a single-instance
 * deployment and wrong the moment there are two; the fix is Redis or the
 * database, and it is deliberately not disguised as being already solved. The
 * layers that do not depend on it — single use, expiry, signatures, binding —
 * are unaffected either way.
 */
@Component
public class QrRateLimiter {

    /** One code should be scanned once. Ten attempts is generous room for a
     *  flaky camera and nothing like a brute-force budget. */
    private static final int TOKEN_LIMIT = 10;
    private static final Duration TOKEN_WINDOW = Duration.ofMinutes(5);

    /** A busy gym desk on a Monday evening. Well above real use, well below
     *  what walking a stolen list would need. */
    private static final int SCANNER_LIMIT = 60;
    private static final Duration SCANNER_WINDOW = Duration.ofMinutes(1);

    private static final int IP_LIMIT = 100;
    private static final Duration IP_WINDOW = Duration.ofMinutes(1);

    /**
     * Refusals that only a guess or a wrong desk produces — INVALID and
     * NOT_AUTHORIZED, never EXPIRED or ALREADY_USED, which a real client with a
     * stale screen causes. Ten in ten minutes locks that scanner out of the
     * endpoint until the window drains. A genuine desk that trips this has a
     * camera reading the wrong thing, and a pause costs it nothing; a script
     * working through guesses gets ten per ten minutes, forever.
     */
    private static final int SCANNER_FAILURE_LIMIT = 10;
    private static final Duration FAILURE_WINDOW = Duration.ofMinutes(10);

    /** Per address, looser: one gym's front desk and its back office share a NAT. */
    private static final int IP_FAILURE_LIMIT = 30;

    /** Stops the maps growing without bound when a key is never seen again. */
    private static final int MAX_KEYS = 50_000;

    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    /** True when this attempt is over quota and must be refused before any
     *  lookup happens — a rate-limited request should cost nothing. */
    public boolean isLimited(String tokenHash, Long scannerUserId, String clientIp) {
        boolean limited = false;
        if (tokenHash != null)    limited |= exceeded("t:" + tokenHash, TOKEN_LIMIT, TOKEN_WINDOW);
        if (scannerUserId != null) limited |= exceeded("s:" + scannerUserId, SCANNER_LIMIT, SCANNER_WINDOW);
        if (clientIp != null)     limited |= exceeded("i:" + clientIp, IP_LIMIT, IP_WINDOW);
        // Checked, not recorded: a failure is counted when it happens (see
        // recordFailure), so a locked-out scanner's attempts do not also have
        // to fail to keep the lock on — the attempt buckets above do that.
        if (scannerUserId != null) limited |= atLeast("fs:" + scannerUserId, SCANNER_FAILURE_LIMIT, FAILURE_WINDOW);
        if (clientIp != null)      limited |= atLeast("fi:" + clientIp, IP_FAILURE_LIMIT, FAILURE_WINDOW);
        return limited;
    }

    /** A presentation the server refused as a guess would be refused. */
    public void recordFailure(Long scannerUserId, String clientIp) {
        if (scannerUserId != null) exceeded("fs:" + scannerUserId, SCANNER_FAILURE_LIMIT, FAILURE_WINDOW);
        if (clientIp != null)      exceeded("fi:" + clientIp, IP_FAILURE_LIMIT, FAILURE_WINDOW);
    }

    /**
     * Forget everything. For the integration suite only: it truncates the
     * database between tests and ids restart at 1, so a scanner in one test is
     * the same number as a stranger in the last, and this singleton would
     * carry that stranger's failures across.
     */
    public void clear() {
        hits.clear();
    }

    private boolean atLeast(String key, int limit, Duration window) {
        Deque<Instant> bucket = hits.get(key);
        if (bucket == null) return false;
        Instant cutoff = Instant.now().minus(window);
        synchronized (bucket) {
            while (!bucket.isEmpty() && bucket.peekFirst().isBefore(cutoff)) bucket.pollFirst();
            return bucket.size() >= limit;
        }
    }

    private boolean exceeded(String key, int limit, Duration window) {
        if (hits.size() > MAX_KEYS) hits.clear();
        Instant now = Instant.now();
        Instant cutoff = now.minus(window);
        Deque<Instant> bucket = hits.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());
        synchronized (bucket) {
            while (!bucket.isEmpty() && bucket.peekFirst().isBefore(cutoff)) bucket.pollFirst();
            // Recorded even when it trips: an attacker who keeps hammering
            // should keep the window full rather than get a free slot for
            // waiting out a rejected attempt.
            bucket.addLast(now);
            return bucket.size() > limit;
        }
    }
}
