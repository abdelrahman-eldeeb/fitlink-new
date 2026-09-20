package com.example.fitlink.auth.model;

import com.example.fitlink.user.model.UserRole;

import java.security.Principal;

/**
 * Who is making this request, according to the server.
 *
 * <p>The whole point of the change this belongs to. Every endpoint used to take
 * the caller's identity from the request — a {@code userId} in the path, a
 * {@code scannerUserId} in a body — which is to say it took the caller's word
 * for it. This comes from a session row looked up by a token the caller had to
 * possess, so it is the first thing in this codebase that is actually known
 * rather than claimed.
 *
 * <p>Reach it in a controller with {@code @AuthenticationPrincipal
 * AuthenticatedUser me}. Never accept an id from the request when this can
 * answer the same question.
 *
 * <p>{@code suspended} is true for a suspended client, coach or gym manager —
 * a suspended admin is not signed in at all (owner decisions 2026-09-19 and
 * 2026-09-20): such a session reaches the short list for its role in
 * {@code SuspendedAccountAccess} and nothing else.
 */
public record AuthenticatedUser(Long userId, String email, UserRole role, Long sessionId,
                                boolean suspended)
        implements Principal {

    /** An account in good standing — every principal but a suspended one. */
    public AuthenticatedUser(Long userId, String email, UserRole role, Long sessionId) {
        this(userId, email, role, sessionId, false);
    }

    @Override
    public String getName() {
        return email;
    }

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }
}
