package com.example.fitlink.common.exception;

import com.example.fitlink.user.model.UserRole;

/**
 * The coach, gym or client on the other end is suspended (or, for a coach or
 * gym, not approved) — so to the caller it is not there (owner rules
 * 2026-09-19: hidden from discovery, then every interaction refused).
 *
 * <p>Still a 404, and still a ResourceNotFoundException, so everything that
 * already treats "not found" as "not available" keeps doing so. What it adds
 * is an error code naming which kind of account — {@code COACH_UNAVAILABLE},
 * {@code GYM_UNAVAILABLE}, {@code CLIENT_UNAVAILABLE} — so the app can show its
 * own translated "not available on FitLink" line on any screen, the English
 * message being only the fallback.
 *
 * <p>Thrown by Discoverability and SuspendedParties.
 */
public class UnavailableAccountException extends ResourceNotFoundException {

    private final String code;

    private UnavailableAccountException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static UnavailableAccountException coach() {
        return new UnavailableAccountException("COACH_UNAVAILABLE", "This coach isn't available on FitLink.");
    }

    public static UnavailableAccountException gym() {
        return new UnavailableAccountException("GYM_UNAVAILABLE", "This gym isn't available on FitLink.");
    }

    public static UnavailableAccountException client() {
        return new UnavailableAccountException("CLIENT_UNAVAILABLE", "This client isn't available on FitLink.");
    }

    /** By the role of the suspended user — a gym is suspended through its manager. */
    public static UnavailableAccountException of(UserRole role) {
        return switch (role) {
            case COACH -> coach();
            case GYM_MANAGER -> gym();
            default -> client();
        };
    }
}
