package com.example.fitlink.auth.service;

import com.example.fitlink.common.exception.TooManyRequestsException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Caps coach sign-ups per IP address: {@value #MAX_PER_WINDOW} an hour.
 *
 * <p>Coach sign-up is anonymous and uploads up to two certificates of up to
 * 5 MB each, which R2 keeps for good (a certificate is the record an approval
 * rests on). Without a cap, anyone could fill the private bucket at the
 * storage bill's expense (FILE_SECURITY §4a, security review 2026-09-30).
 *
 * <p><b>Only successful sign-ups count.</b> A failed one stores nothing — its
 * upload is removed when the transaction rolls back — so a real coach who
 * mistypes the form three times is not locked out, and an attacker still
 * needs a fresh, valid account for every file they leave behind. Five an hour
 * leaves room for a gym signing up its staff from one Wi-Fi.
 *
 * <p>In memory, per instance, like the other limiters here: a restart forgets,
 * and several instances would each allow five. That bounds the abuse; it is not
 * an exact quota.
 */
@Component
public class CoachSignupLimiter {

    static final int MAX_PER_WINDOW = 5;
    static final Duration WINDOW = Duration.ofHours(1);

    private final Map<String, Deque<Instant>> signups = new ConcurrentHashMap<>();

    /** Refuses with 429 when this address has used its sign-ups for the hour. */
    public void check(String ip) {
        Deque<Instant> recent = signups.get(ip);
        if (recent == null) return;
        synchronized (recent) {
            evict(recent, Instant.now());
            if (recent.size() >= MAX_PER_WINDOW) {
                throw new TooManyRequestsException(
                        "Too many coach accounts have been created from this network. "
                        + "Please try again in an hour.");
            }
        }
    }

    public void recordSuccess(String ip) {
        Instant now = Instant.now();
        signups.compute(ip, (k, recent) -> {
            Deque<Instant> d = recent == null ? new ArrayDeque<>() : recent;
            synchronized (d) {
                evict(d, now);
                d.addLast(now);
            }
            return d;
        });
        // Addresses whose hour has passed are dropped, so the map does not
        // keep an entry per address ever seen.
        signups.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                evict(e.getValue(), now);
                return e.getValue().isEmpty();
            }
        });
    }

    /** For tests: every address starts fresh. */
    public void reset() {
        signups.clear();
    }

    private static void evict(Deque<Instant> recent, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!recent.isEmpty() && recent.peekFirst().isBefore(cutoff)) recent.pollFirst();
    }
}
