package com.example.fitlink.common.crypto;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Encrypts third-party OAuth tokens for storage, so a leaked database
 * dump is not a set of live credentials to other people's Strava, Fitbit
 * and Garmin accounts.
 *
 * AES-GCM, not AES-CBC. GCM is authenticated: decryption fails outright
 * if the ciphertext was altered. With CBC an attacker who can write to
 * the column can flip bits and have the result decrypt to something
 * else, and nothing would notice — for a token that means being handed
 * an attacker-chosen value and using it as a credential.
 *
 * STORAGE FORMAT: base64( iv || ciphertext || tag ). The IV is prefixed
 * rather than kept alongside because it is not secret; it only has to be
 * UNIQUE per encryption, which is why it comes from SecureRandom every
 * time. Reusing an IV under the same key breaks GCM catastrophically —
 * it leaks the XOR of the plaintexts and, worse, the authentication key
 * itself. Hence a fresh 12 bytes on every call, never a fixed constant.
 */
@Component
public class TokenCipher {

    /** 96 bits is the size GCM is specified and optimised for; other
     *  lengths go through an extra derivation step and buy nothing. */
    private static final int IV_LENGTH_BYTES = 12;

    /** 128-bit authentication tag — the maximum GCM offers. */
    private static final int TAG_LENGTH_BITS = 128;

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private final String base64Key;
    private final SecureRandom secureRandom = new SecureRandom();
    private SecretKey key;

    public TokenCipher(@Value("${fitlink.crypto.token-key:}") String base64Key) {
        this.base64Key = base64Key;
    }

    /**
     * Validated at startup rather than on first use, so a missing or
     * malformed key is a boot failure with a clear message instead of a
     * runtime error the first time somebody connects Strava — by which
     * point the operator has long stopped watching.
     */
    @PostConstruct
    void init() {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException(
                    "fitlink.crypto.token-key is not set. Generate one with "
                    + "`openssl rand -base64 32` and put it in application-local.properties.");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "fitlink.crypto.token-key is not valid base64. Generate one with "
                    + "`openssl rand -base64 32`.");
        }
        if (decoded.length != 32) {
            throw new IllegalStateException(
                    "fitlink.crypto.token-key must decode to 32 bytes (AES-256); got "
                    + decoded.length + ". Generate one with `openssl rand -base64 32`.");
        }
        this.key = new SecretKeySpec(decoded, "AES");
    }

    /** @return base64( iv || ciphertext || tag ), or null for null input. */
    public String encrypt(String plaintext) {
        if (plaintext == null) return null;
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            byte[] out = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ciphertext, 0, out, iv.length, ciphertext.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            // Deliberately does not include the exception message or the
            // plaintext: this runs on values that are themselves secrets.
            throw new IllegalStateException("Failed to encrypt token.");
        }
    }

    /**
     * @throws IllegalStateException if the value was altered, truncated,
     *         or encrypted under a different key. That is the point of
     *         GCM — callers should treat it as "this connection is no
     *         longer usable", not retry it.
     */
    public String decrypt(String encrypted) {
        if (encrypted == null) return null;
        try {
            byte[] all = Base64.getDecoder().decode(encrypted);
            if (all.length <= IV_LENGTH_BYTES) {
                throw new IllegalArgumentException("ciphertext too short");
            }
            byte[] iv = new byte[IV_LENGTH_BYTES];
            System.arraycopy(all, 0, iv, 0, IV_LENGTH_BYTES);
            byte[] ciphertext = new byte[all.length - IV_LENGTH_BYTES];
            System.arraycopy(all, IV_LENGTH_BYTES, ciphertext, 0, ciphertext.length);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to decrypt token.");
        }
    }
}
