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
 * case: a client that sends a huge body announces it. A chunked request declares
 * nothing, and this cannot stop one — the honest answer for that is a limit at
 * the proxy, which Railway can apply and which sees the bytes before the
 * application does. This is defence in depth beneath that, not a replacement
 * for it.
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
        chain.doFilter(request, response);
    }
}
