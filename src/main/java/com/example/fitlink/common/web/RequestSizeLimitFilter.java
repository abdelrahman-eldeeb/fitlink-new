package com.example.fitlink.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * A ceiling on the size of a request body.
 *
 * <h2>Why this is not covered by anything already present</h2>
 * {@code StoredDocumentPolicy} caps a document at 5 MB, but it runs after
 * Jackson has parsed the body — so a 200 MB JSON document was read into memory
 * in full and then rejected. On a public endpoint that is the denial of service
 * the size cap was meant to prevent, just moved one layer out.
 *
 * <p>Spring Boot has no setting for this. {@code server.tomcat.max-http-form-post-size}
 * sounds like it and is not: it applies to {@code application/x-www-form-urlencoded}
 * bodies that the container parses itself, and never to a JSON body the
 * container hands straight to the application. That gap is easy to miss —
 * the property exists, it has a sensible default, and it does nothing here.
 *
 * <h2>Content-Length, and what it is worth</h2>
 * This reads the declared length and refuses early, which handles the ordinary
 * case: a client that sends a huge body announces it. A chunked request
 * declares nothing, and until 2026-10-22 that was the way past this filter: an
 * anonymous 11 MB chunked sign-up was read and parsed in full (security audit,
 * SA-06). Such a request now gets a body that stops at the same ceiling —
 * reading past it throws {@link RequestTooLargeException}, answered 413 here
 * or by GlobalExceptionHandler, whichever layer was reading. A limit at the
 * proxy is still worth having, since it sees the bytes first.
 *
 * <p>Deliberately generous. It exists to stop the absurd, not to police
 * ordinary requests: a 5 MB certificate becomes about 6.7 MB of base64 plus
 * JSON around it.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestSizeLimitFilter extends OncePerRequestFilter {

    @Value("${fitlink.security.max-request-bytes:10485760}")   // 10 MB
    private long maxBytes;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        long declared = request.getContentLengthLong();
        if (declared > maxBytes) {
            response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
            response.setContentType("application/json");
            response.getWriter().write(
                    "{\"message\":\"Request body is too large.\"}");
            return;
        }
        if (declared >= 0) {
            chain.doFilter(request, response);
            return;
        }
        try {
            chain.doFilter(new BoundedRequest(request, maxBytes), response);
        } catch (IOException | ServletException e) {
            if (!causedByOversize(e)) throw e;
            if (!response.isCommitted()) {
                response.resetBuffer();
                response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
                response.setContentType("application/json");
                response.getWriter().write("{\"message\":\"Request body is too large.\"}");
            }
        }
    }

    /** Whether {@code t} is, or was caused by, a body read past the ceiling. */
    public static boolean causedByOversize(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof RequestTooLargeException) return true;
        }
        return false;
    }

    /** Thrown by the body of a request that did not declare its length, the
     *  moment more than the ceiling has been read from it. */
    public static class RequestTooLargeException extends IOException {
        public RequestTooLargeException() {
            super("Request body is too large.");
        }
    }

    /** The request with its body cut off at {@code max} bytes. */
    private static final class BoundedRequest extends jakarta.servlet.http.HttpServletRequestWrapper {
        private final long max;
        private jakarta.servlet.ServletInputStream bounded;
        private java.io.BufferedReader reader;

        BoundedRequest(HttpServletRequest request, long max) {
            super(request);
            this.max = max;
        }

        @Override
        public jakarta.servlet.ServletInputStream getInputStream() throws IOException {
            if (bounded == null) {
                jakarta.servlet.ServletInputStream in = super.getInputStream();
                bounded = new jakarta.servlet.ServletInputStream() {
                    private long read;

                    private int count(int n) throws IOException {
                        if (n > 0 && (read += n) > max) throw new RequestTooLargeException();
                        return n;
                    }

                    @Override public int read() throws IOException {
                        int b = in.read();
                        if (b >= 0) count(1);
                        return b;
                    }
                    @Override public int read(byte[] b, int off, int len) throws IOException {
                        return count(in.read(b, off, len));
                    }
                    @Override public boolean isFinished() { return in.isFinished(); }
                    @Override public boolean isReady() { return in.isReady(); }
                    @Override public void setReadListener(jakarta.servlet.ReadListener l) { in.setReadListener(l); }
                };
            }
            return bounded;
        }

        @Override
        public java.io.BufferedReader getReader() throws IOException {
            if (reader == null) {
                String encoding = getCharacterEncoding() == null ? "UTF-8" : getCharacterEncoding();
                reader = new java.io.BufferedReader(new java.io.InputStreamReader(getInputStream(), encoding));
            }
            return reader;
        }
    }
}
