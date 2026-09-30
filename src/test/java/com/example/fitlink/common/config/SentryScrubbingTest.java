package com.example.fitlink.common.config;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What must never leave the building.
 *
 * <p>Sentry attaches the HTTP request to every event. Left alone that ships
 * a live bearer token to a third party, where it sits in a retention window
 * — a working credential for the account that just hit an error. This is the
 * one integration where a mistake is irreversible, because the data is
 * already elsewhere by the time anyone notices.
 */
class SentryScrubbingTest {

    @Nested
    @DisplayName("what never reaches Sentry")
    class SentryScrubbing {

        @ParameterizedTest
        @ValueSource(strings = {
                "password", "Password", "user_password", "resetToken", "token",
                "apiSecret", "otp", "PIN", "cardNumber", "cvv", "iban",
                "pdfData", "signing-key", "signingKey", "latitude", "longitude",
        })
        @DisplayName("fields that look like secrets are recognised, however they are spelled")
        void sensitiveFieldsRecognised(String field) {
            assertThat(SentryConfig.looksSensitive(field))
                    .as("%s should be treated as sensitive", field)
                    .isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"bookingId", "status", "amount", "page", "coachProfileId"})
        @DisplayName("ordinary fields are left alone, or an event says nothing useful")
        void ordinaryFieldsKept(String field) {
            assertThat(SentryConfig.looksSensitive(field)).isFalse();
        }

        @Test
        @DisplayName("null is not sensitive and does not throw")
        void nullSafe() {
            assertThat(SentryConfig.looksSensitive(null)).isFalse();
        }
    }
}
