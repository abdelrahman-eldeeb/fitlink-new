package com.example.fitlink.common.exception;

/** Thrown when a lookup by id finds nothing. Mapped to 404 by GlobalExceptionHandler. */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
