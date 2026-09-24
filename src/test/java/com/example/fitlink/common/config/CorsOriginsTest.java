package com.example.fitlink.common.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which browser origins the API answers.
 *
 * <p>Pins the iOS app's origin: Capacitor serves the web build from
 * {@code capacitor://localhost} on every iPhone, and without it every write the
 * app makes through the Cloudflare Tunnel is refused as an invalid CORS
 * request. Pinned just as hard: it is one exact origin, not a pattern, and it
 * goes away with the other development origins in production.
 */
class CorsOriginsTest {

    private static CorsConfiguration cors(boolean allowDevOrigins, List<String> configured) {
        SecurityConfig config = new SecurityConfig(null);
        ReflectionTestUtils.setField(config, "allowDevOrigins", allowDevOrigins);
        ReflectionTestUtils.setField(config, "configuredOrigins", configured);
        return config.corsConfigurationSource()
                .getCorsConfiguration(new MockHttpServletRequest("GET", "/api/specialties"));
    }

    @Test
    @DisplayName("development accepts the iOS app's origin")
    void devAcceptsCapacitor() {
        assertThat(cors(true, List.of()).checkOrigin("capacitor://localhost"))
                .isEqualTo("capacitor://localhost");
    }

    @Test
    @DisplayName("only that exact origin — not another host or port on the capacitor scheme")
    void capacitorIsExact() {
        CorsConfiguration dev = cors(true, List.of());
        assertThat(dev.checkOrigin("capacitor://evil.example")).isNull();
        assertThat(dev.checkOrigin("capacitor://localhost:8080")).isNull();
        assertThat(dev.checkOrigin("capacitor://localhost.evil.example")).isNull();
    }

    @Test
    @DisplayName("with the development origins off, the app's origin goes too")
    void productionDropsCapacitor() {
        CorsConfiguration prod = cors(false, List.of("https://fitlink.pages.dev"));
        assertThat(prod.checkOrigin("capacitor://localhost")).isNull();
        assertThat(prod.checkOrigin("https://fitlink.pages.dev")).isEqualTo("https://fitlink.pages.dev");
    }

    @Test
    @DisplayName("credentials stay off, so no origin here can ride a cookie")
    void noCredentials() {
        assertThat(cors(true, List.of()).getAllowCredentials()).isNotEqualTo(Boolean.TRUE);
    }
}
