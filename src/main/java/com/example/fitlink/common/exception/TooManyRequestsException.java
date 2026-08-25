package com.example.fitlink.common.exception;

/** Rate limit tripped — HTTP 429. See GlobalExceptionHandler. */
public class TooManyRequestsException extends RuntimeException {
    public TooManyRequestsException(String message) {
        super(message);
    }
}
