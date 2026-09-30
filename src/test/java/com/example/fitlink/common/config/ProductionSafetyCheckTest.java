package com.example.fitlink.common.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Production must not be able to start with a development bypass on.
 *
 * <p>The brief asks for a test proving the production configuration cannot
 * return reset tokens. That is the first case below — but the same argument
 * applies to every switch here, so each gets one: a flag that is only checked
 * by a human reading a properties file is not checked.
 *
 * <p>Each case turns exactly one setting bad against an otherwise-valid
 * configuration, so a failure names the setting rather than "something is
 * wrong". {@link #safeConfig()} is the shape a real deployment must have, and
 * the last test asserts it starts — without it these could all pass for the
 * boring reason that nothing ever starts.
 */
class ProductionSafetyCheckTest {

    private static MockEnvironment safeConfig() {
        return new MockEnvironment()
                .withProperty("fitlink.security.password-reset-expose-token", "false")
                .withProperty("fitlink.security.role-guard", "enforce")
                .withProperty("fitlink.security.require-https", "true")
                .withProperty("server.forward-headers-strategy", "framework")
                .withProperty("fitlink.security.cors.allow-dev-origins", "false")
                .withProperty("fitlink.security.cors.allowed-origins",
                        "https://fitlink.pages.dev")
                .withProperty("spring.jpa.hibernate.ddl-auto", "validate")
                .withProperty("server.error.include-stacktrace", "never")
                .withProperty("fitlink.qr.signing-key",
                        "0123456789abcdef0123456789abcdef0123456789=")
                .withProperty("fitlink.time-zone", "Africa/Cairo")
                .withProperty("spring.jackson.time-zone", "Africa/Cairo")
                .withProperty("fitlink.storage.r2.account-id", "acc")
                .withProperty("fitlink.storage.r2.access-key-id", "key")
                .withProperty("fitlink.storage.r2.secret-access-key", "secret")
                .withProperty("fitlink.storage.r2.public-bucket", "fitlink-public")
                .withProperty("fitlink.storage.r2.private-bucket", "fitlink-private")
                .withProperty("fitlink.storage.r2.public-base-url", "https://assets.fitlink.app");
    }

    /**
     * The host zone every case below runs against, stated rather than inherited
     * from {@link ZoneId#systemDefault()} — otherwise this suite would pass on a
     * Cairo laptop and fail in a UTC CI runner, which is exactly the confusion
     * the check exists to remove.
     */
    private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");

    private static void check(MockEnvironment env) {
        ProductionSafetyCheck.verify(env, CAIRO);
    }

    private static void check(MockEnvironment env, ZoneId hostZone) {
        ProductionSafetyCheck.verify(env, hostZone);
    }

    private static void assertRefuses(MockEnvironment env, String expectedMention) {
        assertThatThrownBy(() -> check(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Refusing to start")
                .hasMessageContaining(expectedMention);
    }

    @Nested
    @DisplayName("file storage (phase_bz)")
    class Storage {

        @Test
        @DisplayName("production cannot start without R2 credentials")
        void missingR2KeyRefused() {
            assertRefuses(safeConfig().withProperty(
                    "fitlink.storage.r2.secret-access-key", ""), "secret-access-key");
        }

        @Test
        @DisplayName("production cannot serve pictures from the rate-limited r2.dev address")
        void r2DevRefused() {
            assertRefuses(safeConfig().withProperty(
                    "fitlink.storage.r2.public-base-url", "https://pub-abc.r2.dev"), "r2.dev");
        }
    }

    @Nested
    @DisplayName("development bypasses")
    class Bypasses {

        @Test
        @DisplayName("THE ONE THAT MATTERS: production cannot expose reset tokens")
        void resetTokenExposureRefused() {
            assertRefuses(safeConfig().withProperty(
                            "fitlink.security.password-reset-expose-token", "true"),
                    "password-reset-expose-token");
        }

        @Test
        @DisplayName("Tokens cannot be sold through a gateway that takes no money (phase_bu)")
        void simulatedPaymentsRefused() {
            assertRefuses(safeConfig().withProperty(
                    "fitlink.payments.allow-simulated", "true"), "allow-simulated");
        }

        @Test
        @DisplayName("role authorisation cannot be left in report mode")
        void roleGuardReportModeRefused() {
            assertRefuses(safeConfig().withProperty(
                    "fitlink.security.role-guard", "report"), "role-guard");
        }
    }

    @Nested
    @DisplayName("transport")
    class Transport {

        @Test
        @DisplayName("plain HTTP is refused")
        void httpRefused() {
            assertRefuses(safeConfig().withProperty(
                    "fitlink.security.require-https", "false"), "require-https");
        }

        @Test
        @DisplayName("require-https without forwarded headers is refused — it is a redirect loop")
        void httpsWithoutForwardedHeadersRefused() {
            assertRefuses(safeConfig().withProperty(
                            "server.forward-headers-strategy", ""),
                    "forward-headers-strategy");
        }
    }

    @Nested
    @DisplayName("CORS")
    class Cors {

        @Test
        @DisplayName("the development origin patterns are refused")
        void devOriginsRefused() {
            assertRefuses(safeConfig().withProperty(
                    "fitlink.security.cors.allow-dev-origins", "true"), "allow-dev-origins");
        }

        @Test
        @DisplayName("no configured origin is refused — the real frontend could not write")
        void emptyOriginsRefused() {
            assertRefuses(safeConfig().withProperty(
                    "fitlink.security.cors.allowed-origins", ""), "allowed-origins is empty");
        }

        @Test
        @DisplayName("a wildcard origin is refused")
        void wildcardRefused() {
            assertRefuses(safeConfig().withProperty(
                    "fitlink.security.cors.allowed-origins", "*"), "contains '*'");
        }

        @Test
        @DisplayName("a plain-http origin is refused")
        void httpOriginRefused() {
            assertRefuses(safeConfig().withProperty(
                            "fitlink.security.cors.allowed-origins", "http://fitlink.pages.dev"),
                    "non-https origin");
        }

        @Test
        @DisplayName("several origins are accepted when all are https")
        void multipleHttpsOriginsAccepted() {
            assertThatCode(() -> check(safeConfig().withProperty(
                    "fitlink.security.cors.allowed-origins",
                    "https://fitlink.pages.dev, https://www.fitlink.app")))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("data and error surface")
    class DataAndErrors {

        @Test
        @DisplayName("Hibernate may not alter the schema")
        void ddlAutoRefused() {
            assertRefuses(safeConfig().withProperty(
                    "spring.jpa.hibernate.ddl-auto", "update"), "ddl-auto");
        }

        @Test
        @DisplayName("stack traces may not be returned to callers")
        void stacktraceRefused() {
            assertRefuses(safeConfig().withProperty(
                    "server.error.include-stacktrace", "always"), "include-stacktrace");
        }
    }

    @Nested
    @DisplayName("time")
    class Time {

        @Test
        @DisplayName("an unstated zone is refused — nothing records what the stored times mean")
        void unsetZoneRefused() {
            assertRefuses(safeConfig().withProperty("fitlink.time-zone", ""),
                    "fitlink.time-zone is unset");
        }

        @Test
        @DisplayName("a zone Java does not know is refused")
        void unknownZoneRefused() {
            // "Egypt/Cairo" rather than a plausible-looking abbreviation: "EET"
            // and "EST" are real tzdb ids that ZoneId.of accepts, so they would
            // exercise the mismatch branch instead of this one.
            assertRefuses(safeConfig().withProperty("fitlink.time-zone", "Egypt/Cairo"),
                    "not a zone Java knows");
        }

        @Test
        @DisplayName("THE ONE THAT MATTERS: a UTC host with Cairo data is refused")
        void utcHostRefused() {
            assertThatThrownBy(() -> check(safeConfig(), ZoneId.of("UTC")))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Refusing to start")
                    .hasMessageContaining("the JVM's default zone is 'UTC'")
                    .hasMessageContaining("Africa/Cairo");
        }

        @Test
        @DisplayName("Jackson serializing in a different zone from the one we store in is refused")
        void jacksonZoneMismatchRefused() {
            assertRefuses(safeConfig().withProperty("spring.jackson.time-zone", "UTC"),
                    "spring.jackson.time-zone is 'UTC'");
        }

        @Test
        @DisplayName("a second city is configuration, not a code change")
        void anotherZoneAcceptedWhenEverythingAgrees() {
            MockEnvironment env = safeConfig()
                    .withProperty("fitlink.time-zone", "Europe/Berlin")
                    .withProperty("spring.jackson.time-zone", "Europe/Berlin");
            assertThatCode(() -> check(env, ZoneId.of("Europe/Berlin")))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("secrets")
    class Secrets {

        @Test
        @DisplayName("a missing QR signing key is refused")
        void missingQrKeyRefused() {
            assertRefuses(safeConfig().withProperty("fitlink.qr.signing-key", ""),
                    "signing-key is unset");
        }

        @Test
        @DisplayName("a short QR signing key is refused")
        void shortQrKeyRefused() {
            assertRefuses(safeConfig().withProperty("fitlink.qr.signing-key", "short"),
                    "shorter than 32");
        }
    }

    @Test
    @DisplayName("a correctly configured production instance starts")
    void safeConfigurationStarts() {
        assertThatCode(() -> check(safeConfig())).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("every problem is reported at once, not one deploy at a time")
    void allProblemsReportedTogether() {
        MockEnvironment bad = safeConfig()
                .withProperty("fitlink.security.password-reset-expose-token", "true")
                .withProperty("fitlink.security.require-https", "false")
                .withProperty("fitlink.security.cors.allowed-origins", "*");

        assertThatThrownBy(() -> check(bad))
                .hasMessageContaining("password-reset-expose-token")
                .hasMessageContaining("require-https")
                .hasMessageContaining("contains '*'")
                .hasMessageContaining("3 setting(s) are unsafe");
    }
}
