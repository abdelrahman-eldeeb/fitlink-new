package com.example.fitlink.common.exception;

/**
 * A feature is switched off or has no configured backing service — HTTP 503.
 * See GlobalExceptionHandler.
 *
 * <p>Distinct from a 500: nothing broke. The server is working correctly and
 * is telling the caller this endpoint cannot do its job in this deployment,
 * which is a condition an operator fixes with configuration rather than a bug
 * report.
 */
public class ServiceUnavailableException extends RuntimeException {
    public ServiceUnavailableException(String message) {
        super(message);
    }
}
