package com.example.fitlink.common.validation;

import com.example.fitlink.common.exception.ConflictException;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

/**
 * What may be stored in a field the application will later hand to a browser.
 *
 * <h2>The two problems with an unvalidated URL string</h2>
 * A profile photo, gym cover, panorama or maps link is written by a user and
 * read back by every other user's browser. Nothing validated them, which leaves
 * two distinct holes:
 *
 * <ol>
 *   <li><b>Scheme confusion.</b> {@code javascript:alert(1)} is a perfectly
 *       good string. Put it where a template writes {@code href} or
 *       {@code src} and it is stored XSS that fires in a stranger's session —
 *       and this is a fitness app where a coach's photo is shown to every
 *       client browsing coaches. Even the frontend being careful today is not
 *       a reason to store the payload: the database is the durable part, and
 *       the next screen to render the field inherits the bug.</li>
 *   <li><b>Destination.</b> Nothing fetches these server-side <em>today</em> —
 *       the SSRF audit found the only outbound client targets compile-time
 *       Strava constants. But "today" is doing real work in that sentence.
 *       A thumbnailer, a link preview, an image proxy or a PDF export that
 *       embeds the photo would each turn a stored
 *       {@code http://169.254.169.254/latest/meta-data/} into cloud-credential
 *       theft, and none of those features would look like a security change
 *       while it was being written.</li>
 * </ol>
 *
 * <p>So this rejects both now, while it is a validator on a handful of fields
 * rather than a retrofit across whatever ends up consuming them.
 *
 * <h2>Why hostnames are matched, not resolved</h2>
 * A real SSRF defence resolves the name and checks the address, because
 * {@code evil.example.com} can point at {@code 127.0.0.1} and DNS can change
 * between the check and the fetch. Doing that here would be theatre: it costs a
 * DNS lookup on every profile save to defend a fetch that does not happen. The
 * literal forms are refused because they are free to refuse and they are what
 * an opportunistic payload actually looks like. <b>Whoever adds the first
 * server-side fetch of one of these fields must do the resolve-and-check at the
 * point of fetch</b> — this class is not that, and FILE_SECURITY.md says so.
 */
public final class StoredUrlPolicy {

    private StoredUrlPolicy() {}

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");

    /** Literal forms of "somewhere inside the infrastructure". */
    private static final Set<String> BLOCKED_HOSTS = Set.of(
            "localhost", "127.0.0.1", "0.0.0.0", "::1", "[::1]",
            // The cloud metadata endpoints. Reaching one of these from inside a
            // deployment usually means handing out credentials.
            "169.254.169.254", "metadata.google.internal", "metadata");

    private static final int MAX_LENGTH = 2048;

    /** Accepts the value or throws. Null and blank pass — absent is not invalid. */
    public static void validate(String url, String fieldName) {
        if (url == null || url.isBlank()) return;

        if (url.length() > MAX_LENGTH) {
            throw new ConflictException(fieldName + " is too long.");
        }

        URI uri;
        try {
            uri = new URI(url.trim());
        } catch (URISyntaxException e) {
            throw new ConflictException(fieldName + " is not a valid URL.");
        }

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!ALLOWED_SCHEMES.contains(scheme)) {
            throw new ConflictException(fieldName
                    + " must be an http or https URL. Schemes like javascript:, data: and "
                    + "file: are refused because a stored one becomes script in whichever "
                    + "screen renders the field next.");
        }

        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (host.isBlank()) {
            throw new ConflictException(fieldName + " must name a host.");
        }
        if (BLOCKED_HOSTS.contains(host) || isPrivateAddress(host)) {
            throw new ConflictException(fieldName
                    + " must not point inside a private network. Nothing fetches this "
                    + "field server-side today, and storing an address that would be "
                    + "dangerous if something did is not worth the saving.");
        }
    }

    /** The literal RFC 1918 and loopback ranges, plus link-local. */
    private static boolean isPrivateAddress(String host) {
        if (host.startsWith("10.") || host.startsWith("192.168.")
                || host.startsWith("127.") || host.startsWith("169.254.")) {
            return true;
        }
        if (host.startsWith("172.")) {
            int dot = host.indexOf('.', 4);
            if (dot < 0) return false;
            try {
                int block = Integer.parseInt(host.substring(4, dot));
                return block >= 16 && block <= 31;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return false;
    }
}
