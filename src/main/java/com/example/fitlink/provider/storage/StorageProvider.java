package com.example.fitlink.provider.storage;

import java.time.Duration;

/**
 * Object storage — Cloudflare R2 ({@code R2StorageProvider}).
 *
 * <p>The target architecture is already designed in
 * {@code FILE_SECURITY.md} §4 and this interface is shaped to it rather than
 * to a general-purpose blob store. Three things from that design are baked in
 * here on purpose, because an interface that allows the wrong thing is how the
 * wrong thing gets built:
 *
 * <ol>
 *   <li><b>The caller does not choose the key.</b> {@link #put} takes a
 *       {@code storageKey} the application generated from a UUID; there is no
 *       overload taking a filename. A user-supplied filename as a key is how
 *       path traversal and overwrite-someone-else's-file both happen, and the
 *       way to prevent it is to make it unsayable.</li>
 *   <li><b>Private reads are short-lived signatures, issued after an
 *       authorization check.</b> {@link #signedUrl} takes a duration and has no
 *       "permanent" option. The frontend never receives the secret key or a
 *       URL that outlives the decision that granted it. (A signed URL
 *       does name the bucket and the access-key id; neither grants access.)</li>
 *   <li><b>Visibility is a parameter of the write, not a property discovered
 *       later.</b> Anything not explicitly public is private.</li>
 * </ol>
 *
 * <p><b>What is deliberately absent:</b> listing a bucket, and any method that
 * returns credentials. Neither has a legitimate caller in this application, and
 * both are how a private bucket stops being private.
 *
 * <p>The {@code files} table that FILE_SECURITY §4 describes is not this
 * interface's business: this moves bytes, and the row that records what they
 * are and who owns them is {@code StoredFile}, written by
 * {@code FileStorageService} — the only caller of this interface.
 */
public interface StorageProvider {

    /** Where an object may be read from, which is decided when it is written. */
    enum Visibility {
        /** Anyone with the URL. Profile photos, gym covers, hero slides. */
        PUBLIC,
        /** Reachable only through a freshly signed URL. Everything else. */
        PRIVATE
    }

    boolean isConfigured();

    /**
     * @param storageKey opaque, application-generated. Never a filename.
     * @param contentType the declared type, already verified against the
     *                    bytes' own signature by {@code StoredDocumentPolicy}
     *                    — this does not re-check it and must not be trusted to
     * @param content     the bytes
     * @param visibility  explicit; there is no default, by design. On R2 it
     *                    picks the bucket: R2 has no per-object ACL, so public
     *                    and private live in two buckets rather than one.
     */
    void put(String storageKey, String contentType, byte[] content, Visibility visibility);

    /**
     * The permanent address of a {@link Visibility#PUBLIC} object. Computed,
     * not looked up — nothing to authorise, so nothing to check.
     */
    String publicUrl(String storageKey);

    /**
     * A URL to a {@link Visibility#PRIVATE} object that works for {@code ttl}
     * and then stops.
     *
     * <p>Call this <em>after</em> deciding the caller may have the file, never
     * before: the signature is the grant, so issuing one is the authorization
     * decision taking effect.
     *
     * @param ttl minutes, not days. A long-lived signed URL is a public URL
     *            that has not been shared yet.
     */
    String signedUrl(String storageKey, Duration ttl);

    /** Reads an object back. For server-side work — scanning, re-encoding —
     *  never for streaming a file to a browser, which is what URLs are for. */
    byte[] get(String storageKey, Visibility visibility);

    /**
     * Removes an object.
     *
     * <p>Note what this is not: FILE_SECURITY §4 specifies a <em>soft</em>
     * delete on the {@code files} row, because a certificate referenced by an
     * approval decision must not vanish from the record. This method is the
     * hard removal of bytes, which is a separate and rarer act.
     */
    void delete(String storageKey, Visibility visibility);

    class StorageException extends RuntimeException {
        public StorageException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
