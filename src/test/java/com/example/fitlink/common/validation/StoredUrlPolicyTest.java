package com.example.fitlink.common.validation;

import com.example.fitlink.common.exception.ConflictException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What may be stored in a field a browser will later be handed.
 *
 * <p>Profile photos, gym covers and 360 panoramas are written by users and read
 * back by every other user's browser. Two things must not survive that trip: a
 * scheme that executes, and an address inside the infrastructure.
 *
 * <p>The second one guards a fetch that does not happen yet. That is the point
 * — a thumbnailer, a link preview or a PDF export embedding the photo would
 * each turn a stored metadata address into credential theft, and none of them
 * would look like a security change while being written.
 */
class StoredUrlPolicyTest {

    @Nested
    @DisplayName("ordinary URLs")
    class Accepted {

        @ParameterizedTest
        @ValueSource(strings = {
                "https://cdn.example.com/photo.jpg",
                "http://example.com/a.png",
                "https://example.com:8443/deep/path?x=1#frag",
                "https://maps.google.com/?q=alexandria",
        })
        @DisplayName("http and https to a public host are accepted")
        void publicUrlsAccepted(String url) {
            assertThatCode(() -> StoredUrlPolicy.validate(url, "Photo URL"))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("absent is not invalid")
        void nullAndBlankPass() {
            assertThatCode(() -> StoredUrlPolicy.validate(null, "x"))
                    .doesNotThrowAnyException();
            assertThatCode(() -> StoredUrlPolicy.validate("  ", "x"))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("schemes that execute")
    class Schemes {

        @ParameterizedTest
        @ValueSource(strings = {
                "javascript:alert(1)",
                "JavaScript:alert(1)",
                "  javascript:alert(document.cookie)",
                "data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==",
                "file:///etc/passwd",
                "vbscript:msgbox(1)",
        })
        @DisplayName("THE ONE THAT MATTERS: a stored script URL is refused")
        void scriptSchemesRefused(String url) {
            assertThatThrownBy(() -> StoredUrlPolicy.validate(url, "Photo URL"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("must be an http or https URL");
        }

        @Test
        @DisplayName("a bare string with no scheme is refused")
        void schemelessRefused() {
            assertThatThrownBy(() -> StoredUrlPolicy.validate("example.com/a.png", "Photo URL"))
                    .isInstanceOf(ConflictException.class);
        }
    }

    @Nested
    @DisplayName("addresses inside the infrastructure")
    class Destinations {

        @ParameterizedTest
        @ValueSource(strings = {
                "http://169.254.169.254/latest/meta-data/iam/security-credentials/",
                "http://metadata.google.internal/computeMetadata/v1/",
                "http://localhost:8080/api/admin/users",
                "http://127.0.0.1/",
                "http://10.0.0.5/internal",
                "http://192.168.1.1/router",
                "http://172.16.0.1/",
                "http://172.31.255.254/",
        })
        @DisplayName("private, loopback and metadata addresses are refused")
        void internalRefused(String url) {
            assertThatThrownBy(() -> StoredUrlPolicy.validate(url, "Cover image URL"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("must not point inside a private network");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "https://172.15.0.1/",     // just below the private block
                "https://172.32.0.1/",     // just above it
                "https://172.example.com/",
        })
        @DisplayName("the 172 block is bounded correctly, not matched on the prefix")
        void publicOneSeventyTwoAccepted(String url) {
            assertThatCode(() -> StoredUrlPolicy.validate(url, "Cover image URL"))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("a URL with no host is refused")
        void hostlessRefused() {
            assertThatThrownBy(() -> StoredUrlPolicy.validate("http:///path", "Photo URL"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("must name a host");
        }
    }

    @Test
    @DisplayName("an absurdly long URL is refused")
    void overlongRefused() {
        assertThatThrownBy(() -> StoredUrlPolicy.validate(
                "https://example.com/" + "a".repeat(3000), "Photo URL"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("too long");
    }

    @Test
    @DisplayName("the field name reaches the message")
    void fieldNameInMessage() {
        assertThatThrownBy(() -> StoredUrlPolicy.validate("javascript:1", "Panorama image URL"))
                .hasMessageContaining("Panorama image URL");
    }
}
