package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.service.AuthSessionService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Turns {@code Authorization: Bearer <token>} into an authenticated principal.
 *
 * <p>Does not reject anything. A missing or bad token simply leaves the context
 * anonymous, and the authorisation rules in SecurityConfig decide what that is
 * allowed to reach — which keeps "who are you" and "what may you do" in
 * separate places instead of tangled into one filter.
 *
 * <p>The token is read from a header rather than a cookie. That is what makes
 * this API immune to CSRF by construction: a browser attaches cookies to
 * cross-site requests automatically and never attaches an Authorization header,
 * so a malicious page cannot ride an existing session.
 */
@Component
@RequiredArgsConstructor
public class TokenAuthenticationFilter extends OncePerRequestFilter {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final AuthSessionService sessionService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String token = bearerToken(request);
        if (token != null) {
            sessionService.authenticate(token).ifPresent(user -> {
                var authentication = new UsernamePasswordAuthenticationToken(
                        user, null,
                        // Spring's hasRole("ADMIN") looks for the ROLE_ prefix;
                        // omitting it is the classic way to write a rule that
                        // silently matches nobody.
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            });
        }
        try {
            chain.doFilter(request, response);
        } finally {
            // Threads are pooled and reused. Leaving a principal behind means
            // the next request on this thread inherits somebody else's identity
            // — the worst possible bug, and an easy one to write.
            SecurityContextHolder.clearContext();
        }
    }

    private String bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        if (header == null || !header.startsWith(PREFIX)) return null;
        String token = header.substring(PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }
}
