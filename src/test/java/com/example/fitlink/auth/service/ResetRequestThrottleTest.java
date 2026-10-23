package com.example.fitlink.auth.service;

import com.example.fitlink.common.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** SA-01 (security audit 2026-10-22): reset requests must not spend the login budget. */
class ResetRequestThrottleTest {

    @Test
    void resetRequestsDoNotLockSignInButAreThemselvesLimited() {
        LoginRateLimiter limiter = new LoginRateLimiter();
        for (int i = 0; i < 5; i++) limiter.checkAndRecordResetRequest("Victim@Example.test", "198.51.100." + i);

        assertThatCode(() -> limiter.check("victim@example.test", "203.0.113.9"))
                .as("the owner can still sign in").doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.checkAndRecordResetRequest("victim@example.test", "198.51.100.77"))
                .as("a sixth reset for the same address").isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void loginFailuresDoNotBlockAReset() {
        LoginRateLimiter limiter = new LoginRateLimiter();
        for (int i = 0; i < 5; i++) limiter.recordFailure("forgetful@example.test", "203.0.113.1");
        assertThatCode(() -> limiter.checkAndRecordResetRequest("forgetful@example.test", "203.0.113.1"))
                .as("the person locked out by their own guesses can still ask for a reset")
                .doesNotThrowAnyException();
    }
}
