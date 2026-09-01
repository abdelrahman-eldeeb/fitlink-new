package com.example.fitlink.common.audit;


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
 * The audit trail records what happened; it must not record secrets.
 *
 * <p>A secret written to a log is a secret in every backup of that log, and
 * the values here come from the domain rather than from a careful caller.
 * So redaction is a property of the writer, not of everyone who uses it.
 */
class AuditLogTest {

    @Nested
    @DisplayName("what the audit trail refuses to write down")
    class Redaction {

        private final AuditLog auditLog = new AuditLog();

        @Test
        @DisplayName("an ordinary value survives — the trail has to be useful")
        void ordinaryValuesKept() {
            assertThat(AuditLog.redact("CONFIRMED")).isEqualTo("CONFIRMED");
            assertThat(AuditLog.redact("200.00")).isEqualTo("200.00");
            assertThat(AuditLog.redact("coach@example.com")).isEqualTo("coach@example.com");
        }

        @Test
        @DisplayName("THE ONE THAT MATTERS: a token passed by accident is not written")
        void tokenLikeValueRedacted() {
            // What a session token, a QR credential or a reset token looks like.
            String token = "v1.KkPz9mQxRt7YbNc4WdEf2GhJ1LmNoPqRsTuVwXyZaBc";

            assertThat(AuditLog.redact(token))
                    .as("high-entropy values are redacted whatever key they arrive under, "
                            + "because passing one by mistake is easy and invisible")
                    .isEqualTo("[redacted]");
        }

        @Test
        @DisplayName("a document body is never written")
        void documentRedacted() {
            assertThat(AuditLog.redact("data:application/pdf;base64,JVBERi0xLjQK"))
                    .isEqualTo("[document]");
        }

        @Test
        @DisplayName("recording accepts pairs and rejects a stray value")
        void pairsRequired() {
            assertThatCode(() -> auditLog.record("test.event", "a", 1, "b", 2))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> auditLog.record("test.event", "a"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("a null value does not blow up the trail")
        void nullValueSafe() {
            assertThatCode(() -> auditLog.record("test.event", "userId", null))
                    .doesNotThrowAnyException();
        }
    }
}
