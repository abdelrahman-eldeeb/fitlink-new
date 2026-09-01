package com.example.fitlink.qr.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Forging and tampering with a QR credential.
 *
 * <p>A credential is money: scanning one releases escrow. The token itself
 * carries nothing — no booking id, no amount, no expiry — so the only two
 * attacks on the string are minting one and editing one, and this is where both
 * are refused.
 *
 * <p>The MAC is not what makes a token valid; the database row is. The MAC is a
 * cheap gate in front of the lookup, so a fabricated token is rejected on
 * arithmetic without touching the database — which is what stops an unbounded
 * index probe against {@code qr_credentials} being a denial-of-service lever.
 * That ordering is the thing worth protecting, and it is why every rejection
 * below has to come back identical: a caller who could tell "wrong length" from
 * "bad signature" would have an oracle for building a token one property at a
 * time.
 */
class QrTokenServiceTest {

    /** 32 bytes, the minimum the service accepts. Test-only, obviously. */
    private static final String KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private static final String OTHER_KEY =
            Base64.getEncoder().encodeToString("fedcba9876543210fedcba9876543210".getBytes());

    private QrTokenService service;

    private static QrTokenService started(String key) {
        QrTokenService s = new QrTokenService(key);
        s.init();
        return s;
    }

    @BeforeEach
    void setUp() {
        service = started(KEY);
    }

    @Nested
    @DisplayName("the key must be real before anything is minted")
    class KeyValidation {

        @Test
        @DisplayName("a missing key is a startup failure, not a silent downgrade")
        void missingKeyFailsFast() {
            assertThatThrownBy(() -> started(""))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("signing-key is not set");
        }

        @Test
        @DisplayName("a key that is not base64 is refused")
        void notBase64Refused() {
            assertThatThrownBy(() -> started("not base64 !!!"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("not valid base64");
        }

        @Test
        @DisplayName("a key shorter than 32 bytes is refused")
        void shortKeyRefused() {
            assertThatThrownBy(() -> started(
                    Base64.getEncoder().encodeToString("too short".getBytes())))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("at least 32 bytes");
        }

        @Test
        @DisplayName("a valid key starts")
        void validKeyStarts() {
            assertThatCode(() -> started(KEY)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("what a minted token is")
    class Minting {

        @Test
        @DisplayName("its own tokens authenticate")
        void ownTokensAuthenticate() {
            assertThat(service.isAuthentic(service.mint())).isTrue();
        }

        @Test
        @DisplayName("it carries nothing an attacker could read or edit")
        void tokenIsOpaque() {
            String token = service.mint();
            assertThat(token).startsWith("v1.");
            assertThat(token.split("\\.")).hasSize(3);
            // No id, amount or timestamp — every fact lives server-side.
            assertThat(token).doesNotContainPattern("\\d{4}-\\d{2}-\\d{2}");
        }

        @Test
        @DisplayName("every token is different — 1000 mints, 1000 values")
        void tokensAreUnique() {
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < 1000; i++) seen.add(service.mint());
            assertThat(seen).hasSize(1000);
        }

        @Test
        @DisplayName("the stored form is a hash, so a stolen database yields no credentials")
        void hashIsStable() {
            String token = service.mint();
            assertThat(service.hash(token))
                    .isEqualTo(service.hash(token))
                    .hasSize(64)                       // hex SHA-256
                    .doesNotContain(token);
        }
    }

    @Nested
    @DisplayName("forged tokens")
    class Forgery {

        @Test
        @DisplayName("THE ONE THAT MATTERS: a token signed with another key is refused")
        void wrongKeyRefused() {
            String foreign = started(OTHER_KEY).mint();

            assertThat(service.isAuthentic(foreign))
                    .as("a credential minted with a different signing key must not verify — "
                            + "this is what makes key rotation an emergency lever")
                    .isFalse();
        }

        @Test
        @DisplayName("a hand-built token with a plausible shape is refused")
        void handBuiltRefused() {
            String fake = "v1." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa".getBytes())
                    + "." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("bbbbbbbbbbbbbbbb".getBytes());

            assertThat(service.isAuthentic(fake)).isFalse();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "", " ", ".", "..", "v1.", "v1..", "v2.abc.def", "abc.def",
                "v1.!!!.###", "v1.YWJj", "null", "undefined",
        })
        @DisplayName("malformed shapes are refused rather than throwing")
        void malformedRefused(String candidate) {
            assertThat(service.isAuthentic(candidate)).isFalse();
        }

        @Test
        @DisplayName("null is refused rather than throwing")
        void nullRefused() {
            assertThat(service.isAuthentic(null)).isFalse();
        }

        @Test
        @DisplayName("an absurdly long token is refused before any work is done")
        void overlongRefused() {
            assertThat(service.isAuthentic("v1." + "a".repeat(5000) + ".b")).isFalse();
        }
    }

    @Nested
    @DisplayName("edited tokens")
    class Tampering {

        @Test
        @DisplayName("changing one character of the payload breaks it")
        void editedPayloadRefused() {
            String token = service.mint();
            int dot = token.indexOf('.') + 1;
            char c = token.charAt(dot) == 'A' ? 'B' : 'A';
            String edited = token.substring(0, dot) + c + token.substring(dot + 1);

            assertThat(edited).isNotEqualTo(token);
            assertThat(service.isAuthentic(edited)).isFalse();
        }

        @Test
        @DisplayName("swapping one token's MAC onto another's payload breaks both")
        void splicedMacRefused() {
            String a = service.mint();
            String b = service.mint();
            String spliced = a.substring(0, a.lastIndexOf('.') + 1)
                    + b.substring(b.lastIndexOf('.') + 1);

            assertThat(service.isAuthentic(spliced)).isFalse();
        }

        @Test
        @DisplayName("stripping the MAC breaks it")
        void truncatedRefused() {
            String token = service.mint();
            assertThat(service.isAuthentic(token.substring(0, token.lastIndexOf('.')))).isFalse();
        }

        @Test
        @DisplayName("downgrading the version breaks it")
        void versionEditRefused() {
            String token = service.mint();
            assertThat(service.isAuthentic("v0" + token.substring(2))).isFalse();
        }

        @Test
        @DisplayName("appending to the MAC breaks it")
        void extendedMacRefused() {
            assertThat(service.isAuthentic(service.mint() + "AA")).isFalse();
        }

        /**
         * Every position except the last, and the exception is base64's, not
         * ours.
         *
         * <p>The MAC is 16 bytes, which base64 encodes as 22 characters — 132
         * bits of alphabet carrying 128 bits of value. The final character's
         * low 4 bits are unused, so several different last characters decode to
         * the identical MAC. Editing it therefore produces a token the
         * signature check accepts, and a sweep that included it failed
         * intermittently depending on which character was minted.
         *
         * <p>That is not a hole, and {@link #lastCharacterVariantStillFailsTheLookup}
         * is the reason why: the token is looked up by exact SHA-256, so a
         * variant hashes to something the database does not hold and is
         * refused one step later. Worth knowing rather than papering over —
         * anyone hardening this further should canonicalise the encoding
         * rather than assume the string is unique.
         */
        @Test
        @DisplayName("a token edited anywhere fails — swept across every position")
        void everyPositionMatters() {
            String token = service.mint();
            for (int i = 3; i < token.length() - 1; i++) {   // skip "v1." and the final char
                char original = token.charAt(i);
                char replacement = original == 'A' ? 'B' : 'A';
                String edited = token.substring(0, i) + replacement + token.substring(i + 1);
                assertThat(service.isAuthentic(edited))
                        .as("editing index %d (%s -> %s) should break the token",
                                i, original, replacement)
                        .isFalse();
            }
        }

        @Test
        @DisplayName("a last-character variant is caught by the hash lookup instead")
        void lastCharacterVariantStillFailsTheLookup() {
            String token = service.mint();
            int last = token.length() - 1;
            char replacement = token.charAt(last) == 'A' ? 'B' : 'A';
            String variant = token.substring(0, last) + replacement;

            // It may or may not satisfy the MAC — that depends on the unused
            // bits. What must hold either way is that it is not the same
            // credential, because the lookup is on an exact hash.
            assertThat(service.hash(variant))
                    .as("a variant must not hash to the same row, whatever the MAC says")
                    .isNotEqualTo(service.hash(token));
        }
    }
}
