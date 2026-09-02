package com.example.fitlink.common.exception;

/**
 * Thrown when the request itself is malformed — a missing required field, a
 * value outside its allowed range, an enum name that is not one. Mapped to 400.
 *
 * <p>HANDOFF §0.2a 7. Thirty-one of these conditions used to throw
 * {@link ConflictException} and answer 409, which told the caller the request
 * was fine but the world was not. A client could not tell "you sent nothing"
 * apart from "that slot is already taken", so nothing could decide whether
 * retrying unchanged had any hope — and the frontend could not tell the user
 * which of the two had happened.
 *
 * <p>The distinction is worth keeping straight when adding to either:
 *
 * <ul>
 *   <li><b>400, this class</b> — the request could never succeed as written.
 *       Fix the request.</li>
 *   <li><b>409, {@link ConflictException}</b> — the request is well-formed and
 *       would have succeeded a moment ago, or against different state. Fix the
 *       world, or retry.</li>
 * </ul>
 */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}
