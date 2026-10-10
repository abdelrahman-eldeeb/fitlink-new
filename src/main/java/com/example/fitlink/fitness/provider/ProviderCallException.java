package com.example.fitlink.fitness.provider;

/**
 * A provider data call that did not succeed, with why — because each reason
 * calls for something different: a refused token means the user must
 * reconnect, a rate limit means wait, anything else means try again later.
 *
 * <p>The message never carries the provider's response body (it may echo a
 * token back); only the kind and our own wording.
 */
public class ProviderCallException extends RuntimeException {

    public enum Kind { UNAUTHORIZED, RATE_LIMITED, UNAVAILABLE }

    private final Kind kind;

    public ProviderCallException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
