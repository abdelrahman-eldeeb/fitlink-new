package com.example.fitlink.common.exception;

/** Thrown on a valid-but-conflicting request (e.g. slot already booked). Mapped to 409. */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
