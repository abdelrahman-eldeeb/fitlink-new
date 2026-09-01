package com.example.fitlink.common.audit;

import com.example.fitlink.common.web.CorrelationIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The security and business audit trail.
 *
 * <h2>Why this is not Sentry, and not the ordinary log either</h2>
 * Sentry records what went <em>wrong</em>. Most of what matters here went
 * right: a booking was cancelled, a refund was issued, an administrator
 * suspended an account. Those are not errors and would never reach an error
 * monitor, but they are exactly what someone reconstructing an incident needs.
 * The brief puts it plainly — Sentry is not the authoritative business ledger.
 *
 * <p>It is also deliberately separate from ordinary application logging. A
 * developer's {@code log.debug} exists to be read once and deleted; these
 * entries exist to answer "who did this, to what, and when" months later. Same
 * logger framework, different contract, and a distinct logger name
 * ({@code fitlink.audit}) so a deployment can route them somewhere durable
 * without also shipping every line of Hibernate chatter.
 *
 * <h2>Structured, because it will be searched</h2>
 * Each entry is one line of {@code key=value} pairs, always beginning with the
 * event name and the correlation id. That is greppable without tooling and
 * parses cleanly if a log pipeline ever wants it as JSON. Values are escaped:
 * an entry that can carry a newline is an entry an attacker can use to forge
 * another one.
 *
 * <h2>What must never appear here</h2>
 * Passwords, tokens, OTPs, reset tokens, payment credentials, raw document
 * contents, and health details. The rule this class enforces is narrower than
 * good intentions: {@link #redact} strips anything that looks like a secret
 * from a value, and callers are expected to pass <em>ids</em> rather than
 * contents. Logging "who redeemed which credential" is the point; logging the
 * credential is the opposite of the point.
 *
 * <p>A QR token, a session token and a reset token are all high-entropy
 * strings, so passing one by mistake is easy and invisible. Values that look
 * like one are replaced rather than trusted to the caller's care.
 */
@Component
public class AuditLog {

    private static final Logger log = LoggerFactory.getLogger("fitlink.audit");

    /** Keys whose values are never printed, whatever a caller passes. */
    private static final java.util.Set<String> FORBIDDEN_KEYS = java.util.Set.of(
            "password", "token", "secret", "otp", "pin", "authorization",
            "cookie", "apikey", "api_key", "credential", "pdfdata", "cardnumber");

    public void record(String event, Object... keyValuePairs) {
        if (keyValuePairs.length % 2 != 0) {
            throw new IllegalArgumentException("Audit fields must be key/value pairs");
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("event", event);
        fields.put("correlationId", CorrelationIdFilter.current());
        for (int i = 0; i < keyValuePairs.length; i += 2) {
            String key = String.valueOf(keyValuePairs[i]);
            fields.put(escape(key), valueFor(key, keyValuePairs[i + 1]));
        }
        log.info(fields.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .reduce((a, b) -> a + " " + b)
                .orElse(""));
    }

    private String valueFor(String key, Object raw) {
        String normalisedKey = key.toLowerCase(java.util.Locale.ROOT).replace("_", "");
        if (FORBIDDEN_KEYS.stream().anyMatch(normalisedKey::contains)) {
            return "[redacted]";
        }
        return escape(redact(String.valueOf(raw)));
    }

    /**
     * Catches a secret passed under an innocent key.
     *
     * <p>A long unbroken run of token-alphabet characters is not something a
     * name, an id or a status looks like — it is what a session token, a QR
     * credential or a base64 document body looks like. Replacing those costs a
     * little precision on the rare legitimate long value and removes a whole
     * class of accident.
     */
    static String redact(String value) {
        if (value == null) return "null";
        if (value.startsWith("data:")) return "[document]";
        if (value.length() >= 40 && value.chars().allMatch(
                c -> Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == '.' || c == '=')) {
            return "[redacted]";
        }
        return value;
    }

    /** No newlines, no quotes — one entry stays one entry. */
    private static String escape(String value) {
        String cleaned = value.replace('\n', ' ').replace('\r', ' ').replace('"', '\'');
        return cleaned.contains(" ") ? "\"" + cleaned + "\"" : cleaned;
    }
}
