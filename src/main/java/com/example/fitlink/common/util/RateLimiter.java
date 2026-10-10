package com.example.fitlink.common.util;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A small fixed-memory sliding-window limiter, used to stop the abusable
 * unauthenticated endpoints being hammered: OAuth initiation and
 * callback, and password-reset requests.
 *
 * DELIBERATELY IN-PROCESS, WITH A KNOWN LIMIT. Counts live in this JVM's
 * heap, so they are not shared between instances and are lost on
 * restart. Behind two replicas the effective limit is double what is
 * configured. That is an honest trade for this stage — the app runs as a
 * single instance today — but it means this is NOT a defence against a
 * distributed attacker, and it must move to Redis (or the edge) before
 * this scales out. It raises the cost of casual abuse from one machine,
 * which is what it is here to do.
 *
 * Chosen over a token-bucket library to avoid adding a dependency for
 * ~40 lines, and over a fixed-window counter because a fixed window lets
 * twice the limit through across a boundary — 5 requests at 11:59:59 and
 * 5 more at 12:00:01 both "pass" a per-minute cap.
 */
@Component
public class RateLimiter {

    /** Keyed by caller-supplied bucket, e.g. "pwreset:a@b.com" or
     *  "oauth:STRAVA:1.2.3.4" — the caller decides the granularity. */
    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    /**
     * @return true when the call is allowed and has been counted; false
     *         when the caller is over the limit. Callers should answer a
     *         false the same way they answer success wherever the
     *         endpoint must not leak information (see the password-reset
     *         request endpoint), and with 429 elsewhere.
     */
    public boolean tryAcquire(String key, int maxRequests, Duration window) {
        Instant now = Instant.now();
        Instant cutoff = now.minus(window);

        // compute() so the whole read-evict-append is atomic per key;
        // two concurrent requests for one key cannot both see room that
        // only one of them should get.
        final boolean[] allowed = new boolean[1];
        hits.compute(key, (k, timestamps) -> {
            Deque<Instant> window0 = timestamps == null ? new ArrayDeque<>() : timestamps;
            while (!window0.isEmpty() && window0.peekFirst().isBefore(cutoff)) {
                window0.pollFirst();
            }
            if (window0.size() < maxRequests) {
                window0.addLast(now);
                allowed[0] = true;
            } else {
                allowed[0] = false;
            }
            // Dropping empty deques keeps the map from retaining a key
            // per address ever seen.
            return window0.isEmpty() ? null : window0;
        });
        return allowed[0];
    }

    /**
     * Whether the key is already at its limit, without counting a call — for
     * limiting only the failures of an endpoint (WHOOP's webhook counts its
     * refused deliveries alone).
     */
    public boolean isLimited(String key, int maxRequests, Duration window) {
        Instant cutoff = Instant.now().minus(window);
        // Inside compute, like tryAcquire, so it never reads a deque mid-update.
        final boolean[] limited = new boolean[1];
        hits.computeIfPresent(key, (k, timestamps) -> {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            limited[0] = timestamps.size() >= maxRequests;
            return timestamps.isEmpty() ? null : timestamps;
        });
        return limited[0];
    }

    /** Test seam, and the reset an admin action would use. */
    public void clear(String key) {
        hits.remove(key);
    }

    /** Every bucket under a prefix ("fitness:") — a test seam for suites
     *  that reuse user ids after truncating the database. */
    public void clearPrefix(String prefix) {
        hits.keySet().removeIf(k -> k.startsWith(prefix));
    }
}
