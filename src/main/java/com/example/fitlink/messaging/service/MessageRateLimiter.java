package com.example.fitlink.messaging.service;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Caps how fast one account can send package messages. Every message also
 * lands in the other person's notification bell, so without this a script on a
 * live package could bury its counterpart (security review 2026-09-26).
 *
 * <p>Two sliding windows per sender: a burst limit well above anyone typing,
 * and an hourly one well above a busy conversation. Same shape and the same
 * known limit as {@code QrRateLimiter}: per-instance, in this JVM's heap.
 */
@Component
public class MessageRateLimiter {

    private static final int BURST_LIMIT = 20;
    private static final Duration BURST_WINDOW = Duration.ofMinutes(1);
    private static final int HOURLY_LIMIT = 300;
    private static final Duration HOURLY_WINDOW = Duration.ofHours(1);

    /** Stops the map growing without bound when a key is never seen again. */
    private static final int MAX_KEYS = 50_000;

    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    /** True when this send is over quota; counted either way. */
    public boolean isLimited(Long senderUserId) {
        boolean burst = exceeded("m:" + senderUserId, BURST_LIMIT, BURST_WINDOW);
        boolean hourly = exceeded("h:" + senderUserId, HOURLY_LIMIT, HOURLY_WINDOW);
        return burst || hourly;
    }

    /** For the integration suite, which restarts ids at 1 between tests. */
    public void clear() {
        hits.clear();
    }

    private boolean exceeded(String key, int limit, Duration window) {
        if (hits.size() > MAX_KEYS) hits.clear();
        Instant now = Instant.now();
        Instant cutoff = now.minus(window);
        Deque<Instant> bucket = hits.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());
        synchronized (bucket) {
            while (!bucket.isEmpty() && bucket.peekFirst().isBefore(cutoff)) bucket.pollFirst();
            bucket.addLast(now);
            return bucket.size() > limit;
        }
    }
}
