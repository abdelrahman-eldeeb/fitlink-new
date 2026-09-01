package com.example.fitlink.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Gives every request an id, and puts it where everything else can find it.
 *
 * <h2>What it is for</h2>
 * One booking, one payment or one error currently leaves traces in several
 * places — application logs, the audit log, and eventually Sentry — with
 * nothing tying them together. Answering "what happened to this client's
 * refund?" means correlating by timestamp and hoping. An id threaded through
 * all of them turns that into one search.
 *
 * <p>It lives in SLF4J's {@link MDC}, which the default log pattern can render
 * and which every layer already has access to without passing a parameter down
 * through method signatures that have no business knowing about it.
 *
 * <h2>The inbound header is not trusted</h2>
 * A caller may supply {@code X-Request-Id} so a trace can start at the
 * frontend, which is genuinely useful. It is still attacker-controlled input
 * heading straight for a log file, so it is accepted only if it looks like an
 * id: bounded length, and nothing outside a conservative alphabet. Without that
 * check, a newline in the header lets a caller forge whole log lines —
 * including plausible-looking audit entries — and a few kilobytes of header
 * bloats every line of a request's logging.
 *
 * <p>Anything that fails the check is replaced rather than rejected. The header
 * is a convenience; refusing the request over it would turn a cosmetic problem
 * into an outage.
 *
 * <h2>Why it is cleared in a finally block</h2>
 * Tomcat reuses threads. An id left in the MDC is inherited by whatever request
 * lands on that thread next, which is worse than having no id at all: the logs
 * are then confidently wrong, and the trace leads to another user's activity.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String MDC_KEY = "correlationId";
    public static final String HEADER = "X-Request-Id";

    /** Long enough for a UUID, short enough that a log line stays a log line. */
    private static final int MAX_LENGTH = 64;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String id = sanitise(request.getHeader(HEADER));
        MDC.put(MDC_KEY, id);
        // Echoed back so a caller can quote it in a bug report without having to
        // have logged it themselves.
        response.setHeader(HEADER, id);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    /** The supplied id if it is plausibly one, otherwise a fresh one. */
    static String sanitise(String supplied) {
        if (supplied == null || supplied.isBlank() || supplied.length() > MAX_LENGTH) {
            return UUID.randomUUID().toString();
        }
        for (int i = 0; i < supplied.length(); i++) {
            char c = supplied.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_';
            if (!allowed) return UUID.randomUUID().toString();
        }
        return supplied;
    }

    /** The current request's id, for anything that needs to record it. */
    public static String current() {
        String id = MDC.get(MDC_KEY);
        return id == null ? "no-request" : id;
    }
}
