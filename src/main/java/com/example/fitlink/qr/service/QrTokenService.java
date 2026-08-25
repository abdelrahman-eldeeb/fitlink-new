package com.example.fitlink.qr.service;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Mints and authenticates QR credentials.
 *
 * <h2>What a token is</h2>
 * {@code v1.<32 random bytes>.<HMAC-SHA256 of everything before it>}, all
 * base64url. That is the whole thing. It carries no booking id, no user id, no
 * amount, no expiry — nothing an attacker could read off a photographed code
 * and nothing they could edit into something more useful. Every fact about the
 * credential lives server-side and is looked up by hash.
 *
 * <h2>Why both a MAC and a database lookup</h2>
 * The MAC is not what makes a token valid — the database row is. The MAC is a
 * cheap gate in front of it: a fabricated or edited token is rejected on
 * arithmetic alone, without a query. That matters because the alternative is
 * letting anyone with a URL drive an unbounded number of index probes against
 * {@code qr_credentials}, which is both a denial-of-service lever and a timing
 * side channel. Forgery is infeasible without the signing key, so brute force
 * has to go through 256 bits of randomness instead.
 *
 * <h2>Why the raw token is never stored</h2>
 * Only {@link #hash} goes in the {@code token_hash} column. Verification hashes
 * what it was given and looks that up, so a stolen database yields hashes of
 * credentials, not credentials — the same reason passwords are not stored in
 * the clear. The separately encrypted copy (see QrCredential.tokenEncrypted)
 * exists only so the holder's own image can be redrawn, and it is useless
 * without the AES key, which is not in the database.
 *
 * <p>The signing key comes from {@code application-local.properties} (gitignored,
 * overridden by environment variables in a real deployment) and is validated at
 * boot, so a missing key is a startup failure rather than a silent downgrade to
 * unauthenticated tokens.
 */
@Component
public class QrTokenService {

    private static final String VERSION = "v1";
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    /** 256 bits of CSPRNG output. Guessing one is not a threat model, it is a
     *  rounding error. */
    private static final int TOKEN_BYTES = 32;

    /** The MAC is truncated to 128 bits. Full-length adds nothing against
     *  forgery and makes the QR denser, which makes it harder to scan — a real
     *  cost paid for imaginary security. */
    private static final int MAC_BYTES = 16;

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private final String base64Key;
    private final SecureRandom secureRandom = new SecureRandom();
    private SecretKeySpec signingKey;

    public QrTokenService(@Value("${fitlink.qr.signing-key:}") String base64Key) {
        this.base64Key = base64Key;
    }

    @PostConstruct
    void init() {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException(
                    "fitlink.qr.signing-key is not set. Generate one with "
                    + "`openssl rand -base64 32` and put it in application-local.properties.");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "fitlink.qr.signing-key is not valid base64. Generate one with "
                    + "`openssl rand -base64 32`.");
        }
        if (decoded.length < 32) {
            throw new IllegalStateException(
                    "fitlink.qr.signing-key must decode to at least 32 bytes; got "
                    + decoded.length + ". Generate one with `openssl rand -base64 32`.");
        }
        this.signingKey = new SecretKeySpec(decoded, HMAC_ALGORITHM);
    }

    /** A fresh, signed, unguessable credential. The only moment it exists in
     *  the clear — the caller hashes it, encrypts it, and forgets it. */
    public String mint() {
        byte[] raw = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(raw);
        String payload = VERSION + "." + B64.encodeToString(raw);
        return payload + "." + B64.encodeToString(mac(payload));
    }

    /**
     * Whether this string was minted by us and has not been edited since.
     *
     * <p>Never throws and never explains itself: every malformed shape, every
     * bad version, every wrong MAC returns the same false. A caller that could
     * distinguish "wrong length" from "bad signature" would be an oracle for
     * building a token one property at a time.
     */
    public boolean isAuthentic(String token) {
        if (token == null || token.isEmpty() || token.length() > 200) return false;
        int lastDot = token.lastIndexOf('.');
        if (lastDot <= 0) return false;

        String payload = token.substring(0, lastDot);
        if (!payload.startsWith(VERSION + ".")) return false;

        byte[] presented;
        try {
            presented = Base64.getUrlDecoder().decode(token.substring(lastDot + 1));
        } catch (IllegalArgumentException e) {
            return false;
        }
        // Constant-time: a byte-by-byte comparison that returns early leaks how
        // much of a guessed MAC was right, which is enough to build the rest.
        return MessageDigest.isEqual(presented, mac(payload));
    }

    /** Hex SHA-256 — the stored, lookup-able form. */
    public String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private byte[] mac(String payload) {
        try {
            Mac hmac = Mac.getInstance(HMAC_ALGORITHM);
            hmac.init(signingKey);
            byte[] full = hmac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            byte[] truncated = new byte[MAC_BYTES];
            System.arraycopy(full, 0, truncated, 0, MAC_BYTES);
            return truncated;
        } catch (Exception e) {
            // No message and no token in it — this runs on secret material.
            throw new IllegalStateException("Failed to sign QR credential.");
        }
    }
}
