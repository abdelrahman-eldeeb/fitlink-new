package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.GoogleAuthDtos.GoogleSignInResponse;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.service.GoogleTokenVerifier.GoogleIdentity;

public interface GoogleAuthService {

    /**
     * Verifies a Google ID token and resolves it to one of three outcomes
     * — signed in, must link, or must register. Deliberately does not
     * throw for "no account": that is a normal branch of sign-in, not an
     * error.
     */
    GoogleSignInResponse signIn(String idToken);

    /**
     * Attaches a verified Google identity to an EXISTING account after
     * the caller proves ownership with that account's password. This is
     * the only path that creates a link to an account that already had
     * one, and it never runs implicitly.
     */
    UserResponse linkToExistingAccount(String idToken, String password);

    /**
     * Used by the registration flow to turn the token the signup form was
     * carrying back into a verified identity, so the new account's Google
     * link is created from Google's `sub` and never from anything the
     * signup request asserted.
     */
    GoogleIdentity verifyForRegistration(String idToken);

    /** Records the verified identity against a newly created account, in
     *  the caller's transaction. */
    void linkVerifiedIdentity(User user, GoogleIdentity identity);
}
