package com.example.fitlink.common.exception;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * @RestControllerAdvice means: "watch every @RestController in the app, and
 * if any of their methods throws an exception, route it here instead of
 * letting it crash with a raw stack trace." This is the ONLY place HTTP
 * status codes get decided for errors - no controller needs its own
 * try/catch blocks.
 *
 * Each @ExceptionHandler method below "catches" one specific exception type
 * thrown anywhere in any service. Spring picks the most specific match -
 * e.g. a ResourceNotFoundException goes to handleNotFound(), not
 * handleUnexpected(), even though Exception.class would technically also
 * match it.
 */
@RestControllerAdvice
@lombok.extern.slf4j.Slf4j
public class GlobalExceptionHandler {

    /** Any service throwing ResourceNotFoundException -> HTTP 404. */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ErrorResponse.of(404, "NOT_FOUND", ex.getMessage()));
    }

    /** Still a 404, but naming the kind of account that is not available, so
     *  the app can word it in the user's language (UnavailableAccountException). */
    @ExceptionHandler(UnavailableAccountException.class)
    public ResponseEntity<ErrorResponse> handleUnavailableAccount(UnavailableAccountException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ErrorResponse.of(404, ex.code(), ex.getMessage()));
    }

    /** Still a 409, but with its own error code: the client app keys a
     *  translated "pay what you owe" dialog off it (OutstandingDebtException). */
    @ExceptionHandler(OutstandingDebtException.class)
    public ResponseEntity<ErrorResponse> handleOutstandingDebt(OutstandingDebtException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ErrorResponse.of(409, OutstandingDebtException.CODE, ex.getMessage()));
    }

    /** Not enough Tokens: the usual error body plus the three figures the
     *  checkout shows (InsufficientTokensException). */
    public record TokenShortfallResponse(int status, String error, String message,
                                         java.time.LocalDateTime timestamp,
                                         int required, int available, int missing) {}

    @ExceptionHandler(InsufficientTokensException.class)
    public ResponseEntity<TokenShortfallResponse> handleInsufficientTokens(InsufficientTokensException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new TokenShortfallResponse(409, InsufficientTokensException.CODE, ex.getMessage(),
                        java.time.LocalDateTime.now(), ex.getRequired(), ex.getAvailable(), ex.getMissing()));
    }

    /** Any service throwing ConflictException -> HTTP 409 (valid request, but
     *  conflicts with current state - e.g. "this slot is already booked"). */
    /** A live event stream's device went away mid-write (LiveEventHub). There
     *  is nobody left to answer, and it is not an error worth a stack trace. */
    @ExceptionHandler(org.springframework.web.context.request.async.AsyncRequestNotUsableException.class)
    public void handleClientGone() {
        // nothing to write: the connection is closed
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ErrorResponse.of(409, "CONFLICT", ex.getMessage()));
    }

    /**
     * Rate limit tripped -> HTTP 429.
     *
     * <p>Deliberately above the generic handlers so a limiter's refusal is
     * never mistaken for the failure it was protecting against — a throttled
     * login must not come back looking like a wrong password, or the caller
     * simply retries forever.
     */
    /**
     * A path no controller maps, answered as 404 rather than 500.
     *
     * <p>Spring falls through an unmatched request to static-resource handling,
     * which raises NoResourceFoundException. Without this it landed on the
     * catch-all below and every request to a URL that simply does not exist —
     * a typo, an old client calling a removed endpoint — was reported as a
     * server fault. It also logged a stack trace per hit, so a stale app
     * build could fill the log with errors that were never this server's.
     */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoRoute(
            org.springframework.web.servlet.resource.NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ErrorResponse.of(404, "NOT_FOUND", "Not found."));
    }

    /**
     * The right path, the wrong verb -> HTTP 405.
     *
     * <p>Found by a validation test that used a GET-only path for a POST and got
     * a <b>500</b>. Exactly the same shape as the NoResourceFoundException case
     * above — Spring raises a specific exception, nothing handled it, and the
     * catch-all reported the caller's mistake as a server fault while logging a
     * stack trace per hit. That one was fixed for unmapped URLs and this one was
     * left, because nothing had tried the wrong verb on a real path.
     */
    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleWrongMethod(
            org.springframework.web.HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ErrorResponse.of(405, "METHOD_NOT_ALLOWED",
                        ex.getMethod() + " is not supported for this path."));
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ErrorResponse> handleTooManyRequests(TooManyRequestsException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(ErrorResponse.of(429, "TOO_MANY_REQUESTS", ex.getMessage()));
    }

    /** A feature is off or unconfigured in this deployment -> HTTP 503. */
    @ExceptionHandler(ServiceUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleServiceUnavailable(ServiceUnavailableException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.of(503, "SERVICE_UNAVAILABLE", ex.getMessage()));
    }

    /**
     * A request that could never succeed as written -> HTTP 400.
     *
     * <p>See {@link BadRequestException} for why this is not 409. Above the
     * generic handlers for the same reason the rate limiter is: a caller has to
     * be able to tell "fix your request" from "try again later", and both used
     * to arrive as the same status.
     */
    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.of(400, "BAD_REQUEST", ex.getMessage()));
    }

    /**
     * Bean-validation failures on an {@code @Valid @Valid @RequestBody} -> HTTP 400.
     *
     * <p>Nothing ever threw this before: {@code spring-boot-starter-validation}
     * was a declared dependency that nothing used, so all 109 request bodies
     * were unvalidated and every check was hand-written in a service (§0.2a 6).
     *
     * <p>The message is each failed constraint's own sentence, in field order so
     * identical requests read identically. It used to be the field name plus
     * the default message, and screens showed people "discountValue must be
     * greater than 0.0" (HANDOFF §0.0, 2026-09-14). Every constraint now carries
     * a message a person can act on, and {@code ValidationMessageCoverageTest}
     * keeps it so. The rejected <em>values</em> are still not echoed, since a
     * request body can carry anything.
     */
    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationFailure(
            org.springframework.web.bind.MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .sorted(java.util.Comparator
                        .comparing(org.springframework.validation.FieldError::getField)
                        .thenComparing(org.springframework.validation.FieldError::getDefaultMessage,
                                java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder())))
                .map(org.springframework.validation.FieldError::getDefaultMessage)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.joining(" "));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.of(400, "BAD_REQUEST",
                        detail.isBlank() ? "The request is not valid." : detail));
    }

    /**
     * A body that is not readable at all -> HTTP 400.
     *
     * <p>Malformed JSON, or a value of the wrong type for its field. It used to
     * reach the catch-all and be reported as a 500, which blames the server for
     * the caller's syntax error and buries a real fault among them in the log.
     */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(
            org.springframework.http.converter.HttpMessageNotReadableException ex) {
        // A body cut off at the size ceiling surfaces here when Jackson was the
        // one reading it (SA-06) — too large, not malformed.
        if (com.example.fitlink.common.web.RequestSizeLimitFilter.causedByOversize(ex)) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                    .body(ErrorResponse.of(413, "PAYLOAD_TOO_LARGE", "Request body is too large."));
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.of(400, "BAD_REQUEST",
                        "The request body could not be read. Check that it is valid JSON "
                        + "and that each field has the expected type."));
    }

    /** Malformed input (e.g. an enum string that doesn't match any value) -> HTTP 400. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.of(400, "BAD_REQUEST", ex.getMessage()));
    }

    /** A query or path value that isn't the type the endpoint takes
     *  ({@code ?latitude=abc}). The caller's mistake, so 400, naming only the
     *  parameter — never the value or the exception text. */
    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.of(400, "BAD_REQUEST", "Invalid value for '" + ex.getName() + "'"));
    }

    /** Catch-all safety net: anything we didn't anticipate -> HTTP 500.
     *  Deliberately doesn't leak ex.getMessage() to the client here -
     *  unexpected errors might contain internal details we don't want exposed.
     *
     *  It is logged in full on the server, though. Without that, an unexpected
     *  failure is invisible: the client sees "Something went wrong." and the
     *  logs say nothing at all, which makes any 500 here undiagnosable. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ErrorResponse.of(500, "INTERNAL_ERROR", "Something went wrong."));
    }
}
