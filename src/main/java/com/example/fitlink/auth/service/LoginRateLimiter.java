package com.example.fitlink.auth.service;

import com.example.fitlink.common.exception.TooManyRequestsException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Caps how fast passwords can be guessed.
 *
 * <p>BCrypt makes each attempt slow, which is not the same as making a campaign
 * infeasible: at a few hundred milliseconds a try, an unthrottled endpoint still
 * gives an attacker thousands of guesses an hour against a chosen account. This
 * bounds that directly.
 *
 * <h2>Two buckets, because there are two attacks</h2>
 * <b>Per account</b> stops someone hammering one victim's password. <b>Per
 * address</b> stops the mirror image — one guess each against a thousand
 * accounts, which slips under any per-account limit ever set.
 *
 * <h2>Only failures count</h2>
 * A busy household or gym behind one NAT address logs in legitimately all day
 * and must never be locked out for it. Counting failures alone means normal use
 * is invisible to this class.
 *
 * <h2>Success clears the account, not the address</h2>
 * Signing in correctly proves you are the owner of that account, so its counter
 * resets. The address counter does not: an attacker who happens to hold one
 * valid login would otherwise be able to reset their spray budget at will.
 */
@Component
public class LoginRateLimiter {

    /** Enough for a person who genuinely cannot remember which password they
     *  used; nothing like enough to search a keyspace. */
    private static final int ACCOUNT_FAILURE_LIMIT = 5;
    private static final Duration ACCOUNT_WINDOW = Duration.ofMinutes(15);

    /** Well above a shared address's honest mistakes, far below a spray. */
    private static final int ADDRESS_FAILURE_LIMIT = 20;
    private static final Duration ADDRESS_WINDOW = Duration.ofMinutes(15);

    private static final int MAX_KEYS = 50_000;

    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    /**
     * Refuses when either bucket is full.
     *
     * <p>The message is the same whether the account exists, does not exist, or
     * has simply been guessed at too often, and it names no number. Saying "this
     * account is locked" would confirm the address is registered — turning the
     * throttle into the enumeration oracle that the login error text is already
     * carefully written to avoid being.
     */
    public void check(String email, String clientIp) {
        if (isFull(accountKey(email), ACCOUNT_FAILURE_LIMIT, ACCOUNT_WINDOW)
         || isFull(addressKey(clientIp), ADDRESS_FAILURE_LIMIT, ADDRESS_WINDOW)) {
            throw new TooManyRequestsException(
                    "Too many sign-in attempts. Please wait a few minutes and try again.");
        }
    }

    public void recordFailure(String email, String clientIp) {
        record(accountKey(email));
        record(addressKey(clientIp));
    }

    /**
     * Password-reset requests, counted apart from sign-in failures.
     *
     * <p>They used to go through {@link #check}/{@link #recordFailure}, so
     * anyone who knew an address could ask for five resets and lock its owner
     * out of signing in for fifteen minutes, correct password or not (security
     * audit 2026-10-22, SA-01). A reset request proves nothing about a
     * password, so it has no business spending the budget that guards one.
     * Same limits, separate keys: mail-bombing and link-invalidation stay
     * bounded, and the login buckets see only real guesses.
     */
    public void checkAndRecordResetRequest(String email, String clientIp) {
        String account = accountKey(email) == null ? null : "r" + accountKey(email);
        String address = addressKey(clientIp) == null ? null : "r" + addressKey(clientIp);
        if (isFull(account, ACCOUNT_FAILURE_LIMIT, ACCOUNT_WINDOW)
         || isFull(address, ADDRESS_FAILURE_LIMIT, ADDRESS_WINDOW)) {
            throw new TooManyRequestsException(
                    "Too many reset requests. Please wait a few minutes and try again.");
        }
        record(account);
        record(address);
    }

    /** Clears the account's failures. The address keeps its own — see the class
     *  comment on why that asymmetry is deliberate. */
    public void recordSuccess(String email) {
        failures.remove(accountKey(email));
    }

    private boolean isFull(String key, int limit, Duration window) {
        if (key == null) return false;
        Deque<Instant> bucket = failures.get(key);
        if (bucket == null) return false;
        synchronized (bucket) {
            prune(bucket, window);
            return bucket.size() >= limit;
        }
    }

    private void record(String key) {
        if (key == null) return;
        if (failures.size() > MAX_KEYS) evictHarmless();
        Deque<Instant> bucket = failures.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());
        synchronized (bucket) {
            // Pruned on write as well as read, so an abandoned bucket cannot
            // grow without bound while nobody is checking it.
            prune(bucket, ACCOUNT_WINDOW.compareTo(ADDRESS_WINDOW) >= 0
                    ? ACCOUNT_WINDOW : ADDRESS_WINDOW);
            bucket.addLast(Instant.now());
        }
    }

    /**
     * Makes room without forgetting a lockout. This used to clear the whole map,
     * so anyone able to record ~25,000 junk failures (one per spoofed address)
     * unlocked every account they were guessing at (audit 2026-09-18, FL-18).
     * Now only buckets that could not refuse anything are dropped: those empty
     * after pruning and those still below the smaller of the two limits. A
     * bucket that is actually holding a lock stays.
     */
    private void evictHarmless() {
        int keepAtLeast = Math.min(ACCOUNT_FAILURE_LIMIT, ADDRESS_FAILURE_LIMIT);
        Duration longest = ACCOUNT_WINDOW.compareTo(ADDRESS_WINDOW) >= 0 ? ACCOUNT_WINDOW : ADDRESS_WINDOW;
        failures.entrySet().removeIf(e -> {
            Deque<Instant> bucket = e.getValue();
            synchronized (bucket) {
                prune(bucket, longest);
                return bucket.size() < keepAtLeast;
            }
        });
    }

    private void prune(Deque<Instant> bucket, Duration window) {
        Instant cutoff = Instant.now().minus(window);
        while (!bucket.isEmpty() && bucket.peekFirst().isBefore(cutoff)) bucket.pollFirst();
    }

    /** Lower-cased so {@code Ali@x.com} and {@code ali@x.com} share a bucket
     *  rather than being two free allowances for one account. */
    private String accountKey(String email) {
        return email == null || email.isBlank()
                ? null : "a:" + email.trim().toLowerCase(Locale.ROOT);
    }

    private String addressKey(String clientIp) {
        return clientIp == null || clientIp.isBlank() ? null : "i:" + clientIp;
    }
}
