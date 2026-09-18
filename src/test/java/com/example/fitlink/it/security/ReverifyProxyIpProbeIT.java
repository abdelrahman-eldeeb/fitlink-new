package com.example.fitlink.it.security;

import com.example.fitlink.auth.web.SessionController;
import com.example.fitlink.it.support.IntegrationTestBase;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RE-VERIFICATION PROBE (Agent 2, 2026-09-18): the real embedded Tomcat + filter
 * chain with the PROD proxy settings, asking what SessionController.clientIp —
 * the key LoginRateLimiter and the QR scanner limiter use — resolves to when a
 * client writes its own X-Forwarded-For entry in front of the edge's.
 *
 * The echo endpoint is test-only and sits under /api/auth/login/** so it is
 * public, exactly like the login endpoint whose throttle it stands in for.
 */
@TestPropertySource(properties = {
        // Must match application-prod.properties (native since 2026-09-18).
        "server.forward-headers-strategy=native",
        "server.tomcat.remoteip.remote-ip-header=X-Forwarded-For",
        "server.tomcat.remoteip.protocol-header=X-Forwarded-Proto"})
@Import(ReverifyProxyIpProbeIT.Echo.class)
class ReverifyProxyIpProbeIT extends IntegrationTestBase {

    @TestConfiguration
    @RestController
    static class Echo {
        @GetMapping("/api/auth/login/probe-client-ip")
        String ip(HttpServletRequest request) {
            return SessionController.clientIp(request);
        }
    }

    private String ask(String xff) throws Exception {
        var b = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create("http://localhost:" + port + "/api/auth/login/probe-client-ip")).GET();
        if (xff != null) b.header("X-Forwarded-For", xff);
        return java.net.http.HttpClient.newHttpClient().send(b.build(),
                java.net.http.HttpResponse.BodyHandlers.ofString()).body();
    }

    @Test
    @DisplayName("PROBE X3: under the prod proxy config, a client-written leftmost X-Forwarded-For does not become the limiter key")
    void spoofedXffUnderProdConfig() throws Exception {
        String none = ask(null);
        String edgeOnly = ask("203.0.113.9");
        String spoofed = ask("6.6.6.6, 203.0.113.9");
        String rotating = ask("7.7.7.7, 203.0.113.9");
        System.out.println("PROBE X3 no XFF -> " + none + " | edge-appended only -> " + edgeOnly
                + " | attacker '6.6.6.6, 203.0.113.9' -> " + spoofed + " | '7.7.7.7, …' -> " + rotating);
        assertThat(spoofed).as("key must be the edge-observed client 203.0.113.9").isEqualTo("203.0.113.9");
    }
}
