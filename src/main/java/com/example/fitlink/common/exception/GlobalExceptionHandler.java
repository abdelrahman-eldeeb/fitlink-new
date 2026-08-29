package com.example.fitlink.common.exception;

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

    /** Any service throwing ConflictException -> HTTP 409 (valid request, but
     *  conflicts with current state - e.g. "this slot is already booked"). */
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

    /** Malformed input (e.g. an enum string that doesn't match any value) -> HTTP 400. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.of(400, "BAD_REQUEST", ex.getMessage()));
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
