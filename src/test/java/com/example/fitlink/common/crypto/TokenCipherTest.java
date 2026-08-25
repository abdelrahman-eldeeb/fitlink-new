package com.example.fitlink.common.crypto;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The properties that make this worth having at all: tokens are not
 * readable at rest, the same token does not produce the same ciphertext
 * twice, and tampering is detected rather than silently decrypted.
 */
class TokenCipherTest {

    private static final String KEY = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    private TokenCipher cipher;

    @BeforeEach
    void setUp() {
        cipher = new TokenCipher(KEY);
        cipher.init();
    }

    @Test
    @DisplayName("round-trips a token")
    void roundTrip() {
        String token = "a1b2c3d4e5f6-strava-refresh-token";
        assertThat(cipher.decrypt(cipher.encrypt(token))).isEqualTo(token);
    }

    @Test
    @DisplayName("the plaintext never appears in the stored value")
    void ciphertextDoesNotLeakPlaintext() {
        String token = "super-secret-access-token";
        assertThat(cipher.encrypt(token)).doesNotContain(token);
    }

    @Test
    @DisplayName("the same token encrypts differently every time")
    void ivIsRandomPerCall() {
        String token = "identical-input";
        // A fresh IV per call is what stops an observer of the table
        // learning that two users hold the same token, or that a token
        // was rotated back to a previous value.
        assertThat(cipher.encrypt(token)).isNotEqualTo(cipher.encrypt(token));
    }

    @Test
    @DisplayName("a tampered ciphertext is rejected, not silently decrypted")
    void tamperingIsDetected() {
        byte[] raw = Base64.getDecoder().decode(cipher.encrypt("original-token"));
        // Flip a bit in the ciphertext body, past the 12-byte IV.
        raw[raw.length - 1] ^= 0x01;
        String tampered = Base64.getEncoder().encodeToString(raw);

        assertThatThrownBy(() -> cipher.decrypt(tampered))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("a value encrypted under another key is rejected")
    void wrongKeyIsRejected() {
        String fromOtherDeployment = cipher.encrypt("token");

        TokenCipher other = new TokenCipher(Base64.getEncoder()
                .encodeToString("ffffffffffffffffffffffffffffffff".getBytes()));
        other.init();

        assertThatThrownBy(() -> other.decrypt(fromOtherDeployment))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("null passes through rather than exploding")
    void nullSafe() {
        assertThat(cipher.encrypt(null)).isNull();
        assertThat(cipher.decrypt(null)).isNull();
    }

    @Test
    @DisplayName("a missing or wrong-sized key fails at startup, not at first use")
    void keyValidatedEagerly() {
        assertThatThrownBy(() -> new TokenCipher("").init())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not set");

        assertThatThrownBy(() -> new TokenCipher("not-base64!!!").init())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("base64");

        assertThatThrownBy(() -> new TokenCipher(
                Base64.getEncoder().encodeToString("too-short".getBytes())).init())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }
}
