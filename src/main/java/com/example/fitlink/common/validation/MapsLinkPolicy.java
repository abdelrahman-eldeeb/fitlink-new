package com.example.fitlink.common.validation;

import com.example.fitlink.common.exception.BadRequestException;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What a gym's "Google Maps link" may be.
 *
 * <p>The field arrives from the anonymous gym sign-up and from the gym's own
 * profile, and every screen that shows a gym renders it as a link — the admin
 * approval queue included. Stored as typed, a {@code javascript:} value ran as
 * script in the app's origin, where the signed-in user's bearer token lives,
 * whenever the link was opened in the same tab (security audit 2026-10-22,
 * SA-08). Only an https link to Google Maps is a Google Maps link, so that is
 * all this accepts.
 */
public final class MapsLinkPolicy {

    private MapsLinkPolicy() {}

    /** google.com, google.com.eg, maps.google.co.uk, … and Google's two shorteners. */
    private static final Pattern GOOGLE_HOST =
            Pattern.compile("^((www|maps)\\.)?google\\.[a-z]{2,3}(\\.[a-z]{2})?$");

    /**
     * @return the link to store, trimmed; blank stays blank (no link)
     * @throws BadRequestException for anything that is not an https Google Maps link
     */
    public static String validate(String url) {
        if (url == null) return null;
        String trimmed = url.trim();
        if (trimmed.isEmpty()) return trimmed;
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (Exception e) {
            throw invalid();
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        boolean google = GOOGLE_HOST.matcher(host).matches()
                || host.equals("maps.app.goo.gl") || host.equals("goo.gl");
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !google || uri.getUserInfo() != null
                || trimmed.length() > 2000) {
            throw invalid();
        }
        return trimmed;
    }

    private static BadRequestException invalid() {
        return new BadRequestException("Paste the link Google Maps gives you when you share the gym's location "
                + "(it starts with https://maps.app.goo.gl/ or https://www.google.com/maps).");
    }
}
