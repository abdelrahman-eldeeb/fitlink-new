package com.example.fitlink.common.idempotency;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Decides what to do with a request that arrived carrying an idempotency key.
 *
 * <p>Deliberately not transactional. Every database touch happens inside
 * {@link IdempotencyStore}, whose methods each open their own transaction for
 * the reasons set out there; wrapping this in one would join them together and
 * quietly undo it.
 *
 * <h2>Retention</h2>
 * Nothing prunes {@code idempotency_keys} yet. It grows by one row per
 * key-carrying request, which for five purchase endpoints is small, but it is
 * unbounded and should get a sweep (delete COMPLETED rows older than a day or
 * two) before it matters. There is an index on {@code created_at} ready for it.
 */
@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private final IdempotencyStore store;

    /** What the caller should do next. */
    public sealed interface Decision {

        /** Nobody has this key: go and do the work, then report back with {@code id}. */
        record Proceed(Long id) implements Decision {}

        /** Already done. Hand back exactly what the first attempt answered. */
        record Replay(int status, String body) implements Decision {}

        /** The first attempt is still running. */
        record StillRunning() implements Decision {}

        /**
         * This key was used for a different request body.
         *
         * <p>Not a replay, and not a fresh execution: either would be acting on
         * a guess about which of the two bodies the client meant. It is a bug
         * in the client, and saying so is more useful than papering over it.
         */
        record BodyMismatch() implements Decision {}
    }

    public Decision begin(Long userId, String key, String endpoint, byte[] body) {
        String fingerprint = fingerprint(body);
        try {
            return new Decision.Proceed(store.claim(userId, key, endpoint, fingerprint));
        } catch (DataIntegrityViolationException lostTheRace) {
            // Caught here, outside the claim's transaction, because that
            // transaction is now rollback-only and cannot be used to read
            // anything — see IdempotencyStore.claim.
            return resolveCollision(userId, key, fingerprint);
        }
    }

    /**
     * Somebody else holds this key. Read their row and work out which of the
     * three answers this is.
     */
    private Decision resolveCollision(Long userId, String key, String fingerprint) {
        IdempotencyKey existing = store.find(userId, key).orElse(null);
        if (existing == null) {
            // The winner released its claim between our failed insert and this
            // read — their work failed. Treat it as still running rather than
            // racing them for the key: the client retries and gets a clean run.
            return new Decision.StillRunning();
        }
        if (!fingerprint.equals(existing.getRequestFingerprint().trim())) {
            return new Decision.BodyMismatch();
        }
        if (existing.getState() == IdempotencyState.COMPLETED) {
            return new Decision.Replay(
                    existing.getResponseStatus() == null ? 200 : existing.getResponseStatus(),
                    existing.getResponseBody() == null ? "" : existing.getResponseBody());
        }
        return new Decision.StillRunning();
    }

    public void succeeded(Long id, int status, String body) {
        store.complete(id, status, body);
    }

    public void failed(Long id) {
        store.release(id);
    }

    /**
     * SHA-256 of the body, hex.
     *
     * <p>The raw bytes, not the parsed object: this is asking "is it the same
     * request?", and the honest answer is about what was sent. A client that
     * reorders its JSON keys between retries gets a mismatch, which is correct
     * — it did send something different, and this cannot know the two were
     * meant to be the same.
     */
    static String fingerprint(byte[] body) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(body == null ? new byte[0] : body));
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is required of every JVM. If it is missing, nothing here
            // can be trusted to be doing what it says.
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
