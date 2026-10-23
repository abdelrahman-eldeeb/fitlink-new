package com.example.fitlink.common.validation;

import com.example.fitlink.common.exception.BadRequestException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** SA-08 (security audit 2026-10-22): a gym's map link is rendered as a link on every gym screen. */
class MapsLinkPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "https://maps.app.goo.gl/AbCdEf123",
            "https://www.google.com/maps/place/Alexandria",
            "https://maps.google.com/?q=31.2,29.9",
            "https://www.google.com.eg/maps/@31.2,29.9,15z",
            "  https://goo.gl/maps/xyz  "})
    void acceptsGoogleMapsLinks(String url) {
        assertThat(MapsLinkPolicy.validate(url)).isEqualTo(url.trim());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "javascript:alert(document.domain)",
            "JavaScript:fetch('//x/'+localStorage.fitlink_session_token)",
            "data:text/html,<script>alert(1)</script>",
            "http://maps.google.com/?q=1",
            "https://evil.example/maps",
            "https://google.com.evil.example/maps",
            "https://user@www.google.com/maps",
            "//www.google.com/maps",
            "not a url"})
    void refusesEverythingElse(String url) {
        assertThatThrownBy(() -> MapsLinkPolicy.validate(url)).isInstanceOf(BadRequestException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void blankMeansNoLink(String url) {
        assertThat(MapsLinkPolicy.validate(url)).isEmpty();
    }
}
