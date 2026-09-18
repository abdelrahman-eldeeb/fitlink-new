package com.example.fitlink.security;

import com.example.fitlink.auth.service.LoginRateLimiter;
import com.example.fitlink.auth.web.SessionController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * SECURITY PROBE (audit 2026-09-18, Agent 2). Asserts the SECURE behaviour; a
 * failing test is evidence. No password is submitted anywhere — the limiter is
 * driven directly, exactly as AuthController.rateLimited drives it.
 */
class LoginThrottleProbeTest {

    @Test
    @DisplayName("PROBE: the address the limiter keys on is not taken from a client-supplied X-Forwarded-For")
    void clientIpIsNotSpoofable() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("203.0.113.9");               // what the edge / RemoteIpValve says
        req.addHeader("X-Forwarded-For", "6.6.6.6, 203.0.113.9"); // attacker's value first, proxy appended
        String ip = SessionController.clientIp(req);
        System.out.println("PROBE clientIp -> " + ip);
        assertThat(ip).as("leftmost XFF is attacker-controlled").isEqualTo("203.0.113.9");
    }

    @Test
    @DisplayName("PROBE: flooding the limiter with junk keys does not reset a victim account's lockout")
    void keyFloodDoesNotClearLockout() {
        LoginRateLimiter limiter = new LoginRateLimiter();
        for (int i = 0; i < 5; i++) limiter.recordFailure("victim@example.test", "198.51.100." + i);
        assertThatThrownBy(() -> limiter.check("victim@example.test", "198.51.100.200"))
                .as("victim locked after 5 failures").isNotNull();

        // Each failure adds an account key and an address key; 25,001 spoofed
        // (email, ip) pairs push the map past MAX_KEYS = 50,000.
        for (int i = 0; i < 25_001; i++) {
            limiter.recordFailure("junk" + i + "@example.test", "10." + (i >> 16) + "." + ((i >> 8) & 255) + "." + (i & 255));
        }
        boolean stillLocked;
        try { limiter.check("victim@example.test", "198.51.100.201"); stillLocked = false; }
        catch (RuntimeException e) { stillLocked = true; }
        System.out.println("PROBE keyFlood -> victim still locked: " + stillLocked);
        assertThat(stillLocked).as("the lockout survived a key flood").isTrue();
    }

    @Test
    @DisplayName("control: per-account lock does engage")
    void accountLockEngages() {
        LoginRateLimiter limiter = new LoginRateLimiter();
        assertThatCode(() -> limiter.check("a@example.test", "1.1.1.1")).doesNotThrowAnyException();
        for (int i = 0; i < 5; i++) limiter.recordFailure("a@example.test", "1.1.1." + i);
        assertThatThrownBy(() -> limiter.check("A@Example.test", "9.9.9.9")).isNotNull();
    }
}
