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
 */
public record AuthenticatedUser(Long userId, String email, UserRole role, Long sessionId)
        implements Principal {

    @Override
    public String getName() {
        return email;
    }

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }
}
