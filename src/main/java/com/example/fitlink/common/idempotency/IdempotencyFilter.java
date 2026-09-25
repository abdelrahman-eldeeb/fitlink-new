package com.example.fitlink.common.idempotency;

import com.example.fitlink.auth.model.AuthenticatedUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Makes a POST safe to retry, when the client asks for it by name.
 *
 * <h2>The bug this closes</h2>
 * A double-tapped Buy button, or a client retrying after a timeout it could not
 * tell from a failure, executes the operation twice. §6n stopped two purchases
 * the <em>rules</em> forbid — one active package per coach — by locking the
 * client's row. This is the other half: two purchases the rules permit, which
 * no lock can distinguish from two genuine ones. Only the client knows they are
 * the same attempt, so only the client can say so, and
 * {@code Idempotency-Key} is how.
 *
 * <h2>Opt-in, deliberately</h2>
 * No header, no behaviour change. Making it mandatory would turn every purchase
 * screen into a 400 until the frontend catches up; the mechanism goes in first
 * and the frontend starts sending keys after.
 *
 * <h2>Where this sits, and what runs before it</h2>
 * A filter rather than an interceptor because it needs both the raw request
 * body (to fingerprint) and the raw response body (to store), and an
 * interceptor can wrap neither. It is unordered, so Boot registers it after the
 * security chain — which is what puts an authenticated principal in the context
 * by the time it runs.
 *
 * <p>It therefore runs <b>before</b> {@code RoleGuard} and
 * {@code OwnershipGuard}, which are interceptors inside the dispatcher. A
 * request those will refuse claims a key first and has it released a moment
 * later, because anything that is not a 2xx releases. Untidy, harmless, and the
 * alternative — teaching this filter the authorisation rules — is worse.
 *
 * <h2>What is not stored</h2>
 * Only 2xx responses. A failure releases the claim, so a retry genuinely
 * retries rather than being handed a preserved error forever. A 2xx body over
 * {@link #MAX_STORED_RESPONSE_BYTES} also releases: it cannot be replayed
 * faithfully, and pretending otherwise would be worse than the ordinary
 * duplicate this was meant to prevent. Both are logged.
 */
@Component
@RequiredArgsConstructor
public class IdempotencyFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyFilter.class);

    public static final String HEADER = "Idempotency-Key";

    /** Matches the column, so an over-long key is refused rather than truncated. */
    static final int MAX_KEY_LENGTH = 200;

    /** These responses are small DTOs; the cap exists to stop a surprise. */
    static final int MAX_STORED_RESPONSE_BYTES = 64 * 1024;

    /**
     * The endpoints where a duplicate costs money or takes a seat.
     *
     * <p>Listed rather than applied to every POST on purpose: every other POST
     * is either already idempotent by construction, or harmless to repeat, and
     * buffering the body of all of them to protect none of them is a cost with
     * no return. Another endpoint is one line.
     */
    private static final List<String> GUARDED = List.of(
            "/api/bookings",
            "/api/client-packages/purchase",
            "/api/client-memberships/purchase",
            "/api/classes/*/registrations",
            // phase_bu: a card checkout for Tokens, and admin's manual Token
            // adjustment — a double click must not grant twice.
            "/api/clients/*/tokens/purchases",
            "/api/admin/tokens/clients/*/adjustments");

    private static final AntPathMatcher PATHS = new AntPathMatcher();

    private final IdempotencyService idempotency;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equalsIgnoreCase(request.getMethod())
                || request.getHeader(HEADER) == null
                || GUARDED.stream().noneMatch(p -> PATHS.match(p, request.getRequestURI()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String key = request.getHeader(HEADER).trim();
        if (key.isEmpty() || key.length() > MAX_KEY_LENGTH) {
            problem(response, HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must be between 1 and " + MAX_KEY_LENGTH + " characters.");
            return;
        }

        Long userId = currentUserId();
        if (userId == null) {
            // Nothing to scope the key to. These endpoints all require a
            // session, so the request is about to be refused anyway — let it
            // be refused for the real reason rather than this one.
            chain.doFilter(request, response);
            return;
        }

        byte[] body = request.getInputStream().readAllBytes();
        HttpServletRequest replayable = new CachedBodyRequest(request, body);
        String endpoint = request.getMethod() + " " + request.getRequestURI();

        switch (idempotency.begin(userId, key, endpoint, body)) {
            case IdempotencyService.Decision.Replay(int status, String stored) ->
                    write(response, status, stored);

            case IdempotencyService.Decision.StillRunning ignored ->
                    problem(response, HttpStatus.CONFLICT,
                            "That request is already being processed. Wait for it to finish.");

            case IdempotencyService.Decision.BodyMismatch ignored ->
                    problem(response, HttpStatus.UNPROCESSABLE_ENTITY,
                            "This Idempotency-Key was already used for a different request.");

            case IdempotencyService.Decision.Proceed(Long claimId) ->
                    executeAndRecord(claimId, key, replayable, response, chain);
        }
    }

    /** Run the real handler, then keep or discard the claim on what it answered. */
    private void executeAndRecord(Long claimId, String key, HttpServletRequest request,
                                  HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ContentCachingResponseWrapper captured = new ContentCachingResponseWrapper(response);
        try {
            chain.doFilter(request, captured);
        } catch (RuntimeException | IOException | ServletException e) {
            // The claim must not outlive a request that blew up, or the retry
            // that follows is answered with a 409 forever.
            idempotency.failed(claimId);
            captured.copyBodyToResponse();
            throw e;
        }

        int status = captured.getStatus();
        byte[] body = captured.getContentAsByteArray();
        // Written back before anything else can fail: the client's response is
        // owed to them whatever happens to the bookkeeping below.
        captured.copyBodyToResponse();

        if (status < 200 || status >= 300) {
            idempotency.failed(claimId);
        } else if (body.length > MAX_STORED_RESPONSE_BYTES) {
            log.warn("Idempotency-Key {} released: response of {} bytes is over the {} byte store "
                     + "limit, so a retry would re-execute rather than replay.",
                     key, body.length, MAX_STORED_RESPONSE_BYTES);
            idempotency.failed(claimId);
        } else {
            idempotency.succeeded(claimId, status, new String(body, StandardCharsets.UTF_8));
        }
    }

    private Long currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser me
                ? me.userId() : null;
    }

    private void write(HttpServletResponse response, int status, String body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(body);
    }

    /** Shaped like GlobalExceptionHandler's body, so a client parses one thing. */
    private void problem(HttpServletResponse response, HttpStatus status, String message)
            throws IOException {
        write(response, status.value(),
                "{\"status\":" + status.value() + ",\"error\":\"" + status.name()
                + "\",\"message\":\"" + message + "\"}");
    }
}
