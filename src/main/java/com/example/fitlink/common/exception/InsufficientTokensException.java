package com.example.fitlink.common.exception;

import lombok.Getter;

/**
 * A client tried to pay with more FitLink Tokens than they hold (phase_bu). A
 * 409 like any other conflict, but answered with the code
 * {@code INSUFFICIENT_TOKENS} and the three numbers, so the app can show
 * "Required 15 · Available 8 · Missing 7" and offer the Token store instead of
 * a bare sentence.
 *
 * <p>Every figure is the server's: the Token cost of the price it resolved,
 * and the balance it read under the wallet lock.
 */
@Getter
public class InsufficientTokensException extends ConflictException {

    public static final String CODE = "INSUFFICIENT_TOKENS";

    private final int required;
    private final int available;
    private final int missing;

    public InsufficientTokensException(int required, int available) {
        super("Not enough FitLink Tokens: this costs " + required + " and you have " + available
                + ". Buy " + (required - available) + " more to continue.");
        this.required = required;
        this.available = available;
        this.missing = required - available;
    }
}
