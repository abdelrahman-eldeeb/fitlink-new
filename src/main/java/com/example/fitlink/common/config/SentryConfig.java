package com.example.fitlink.common.config;

import com.example.fitlink.common.web.CorrelationIdFilter;
import io.sentry.Sentry;
import io.sentry.SentryOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

/**
 * Error monitoring, and the rules about what must never leave the building.
 *
 * <h2>Off unless a DSN is set</h2>
 * The Sentry starter does nothing without {@code sentry.dsn}, so development
 * and the test suite are unaffected by its presence. That is the right default:
 * an error monitor that silently starts shipping payloads from a developer's
 * laptop is a data-protection problem, not a convenience.
 *
 * <h2>What is scrubbed, and why the defaults are not enough</h2>
 * Sentry attaches the HTTP request to every event. Left alone, that means the
 * {@code Authorization} header — a live bearer token, which is a working
 * credential for the account that just hit an error — travels to a third party
 * and sits in its retention window. Cookies, and any body containing a
 * password, reset token or document, are the same problem.
 *
 * <p>{@code sendDefaultPii} is off, which handles the obvious cases, and the
 * {@link SentryOptions#setBeforeSend} hook below removes the rest explicitly.
 * Belt and braces on purpose: this is the one integration where a mistake is
 * irreversible, because the data is already somewhere else by the time anyone
 * notices.
 *
 * <h2>4xx is not an error</h2>
 * The brief asks for a 0.3% server-error target and, in the same breath, that
 * expected 400/401/403 responses are not counted as server errors. They are the
 * system working: a client sent something wrong, or asked for something that is
 * not theirs, and was told so. Counting them would bury the 5xx signal under
 * routine traffic and make the target meaningless — the number would be
 * dominated by how many people mistype a password.
 *
 * <p>The application's exception handling already maps those to status codes
 * rather than letting them propagate, so they never reach Sentry's uncaught
 * handler. What does reach it is an unhandled exception, which is by definition
 * a 500 and by definition worth knowing about.
 *
 * <h2>The correlation id ties it together</h2>
 * Every event carries the request's id as a tag, so an entry in the audit log
 * and its Sentry event can be lined up without guessing from timestamps.
 */
@Configuration
public class SentryConfig implements io.sentry.Sentry.OptionsConfiguration<SentryOptions> {

    private static final Logger log = LoggerFactory.getLogger(SentryConfig.class);

    /** Header names never sent, whatever else is attached. */
    private static final List<String> SCRUBBED_HEADERS = List.of(
            "authorization", "cookie", "set-cookie", "x-api-key", "proxy-authorization");

    /** Substrings that mark a field as never-send, matched case-insensitively. */
    private static final List<String> SCRUBBED_FIELDS = List.of(
            "password", "token", "secret", "otp", "pin", "credential",
            "card", "cvv", "iban", "pdfdata", "signing-key",
            // A client's current position rides discovery queries as
            // ?latitude=&longitude= (phase_by) — personal data, not a secret,
            // but no reason for an error report to carry it.
            "latitude", "longitude");

    @Override
    public void configure(SentryOptions options) {
        if (options.getDsn() == null || options.getDsn().isBlank()) {
            log.info("Sentry has no DSN — error monitoring is off. "
                    + "Set sentry.dsn in the deployed environment to enable it.");
            return;
        }
        // Never send personally identifying request data by default: usernames,
        // IP addresses and request bodies are all opt-in rather than opt-out.
        options.setSendDefaultPii(false);
        options.setAttachStacktrace(true);

        options.setBeforeSend((event, hint) -> {
            var request = event.getRequest();
            if (request != null) {
                if (request.getHeaders() != null) {
                    request.getHeaders().keySet().removeIf(h ->
                            SCRUBBED_HEADERS.contains(h.toLowerCase(Locale.ROOT)));
                }
                request.setCookies(null);
                // The body can hold a password, a reset token or a base64
                // document. There is no version of it worth the risk.
                request.setData(null);
                request.setQueryString(scrubQuery(request.getQueryString()));
            }
            event.getExtras().keySet().removeIf(SentryConfig::looksSensitive);
            event.setTag("correlationId", CorrelationIdFilter.current());
            return event;
        });
    }

    /**
     * Query strings should not carry secrets — the QR token travels in a POST
     * body precisely so it stays out of logs — but a future endpoint might, and
     * this costs nothing.
     */
    private static String scrubQuery(String query) {
        if (query == null || query.isBlank()) return query;
        String[] parts = query.split("&");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            int eq = part.indexOf('=');
            String key = eq < 0 ? part : part.substring(0, eq);
            if (out.length() > 0) out.append('&');
            out.append(key).append(looksSensitive(key) ? "=[redacted]"
                    : (eq < 0 ? "" : part.substring(eq)));
        }
        return out.toString();
    }

    static boolean looksSensitive(String key) {
        if (key == null) return false;
        String normalised = key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        return SCRUBBED_FIELDS.stream()
                .map(f -> f.replace("-", ""))
                .anyMatch(normalised::contains);
    }
}
