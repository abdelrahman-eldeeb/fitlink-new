package com.example.fitlink.user.dto;

import com.example.fitlink.user.dto.UserDtos.UserResponse;

/**
 * Shapes for Google sign-in. Kept out of UserDtos, which is already long
 * and is about the user domain generally rather than one auth mechanism.
 */
public final class GoogleAuthDtos {
    private GoogleAuthDtos() {}

    /** The ID token as handed to the browser by Google Identity Services.
     *  Never an email, name or id — anything the client could simply
     *  assert about itself would be worthless here. */
    public record GoogleSignInRequest(String idToken) {}

    /**
     * What happened, in a form the frontend can branch on without parsing
     * a message string.
     */
    public enum GoogleSignInOutcome {
        /** Token verified and already linked — the user is signed in. */
        SUCCESS,

        /**
         * A FitLink account already uses this verified email, but no
         * Google identity is linked to it. We do NOT merge on the
         * strength of a matching address: doing so silently would let
         * anyone who can obtain a Google token for an address take over
         * the FitLink account that happens to share it. The user proves
         * they own the existing account first, via
         * POST /api/auth/google/link.
         */
        LINK_REQUIRED,

        /**
         * Nobody has this identity or this email. The token is good, but
         * an account cannot be created from it alone — see
         * GoogleAuthServiceImpl for why this is not a silent insert.
         */
        REGISTRATION_REQUIRED
    }

    /** Verified profile fields, echoed back only to prefill the signup
     *  form. Values here came from Google, not from the caller. */
    public record GoogleProfile(
            String email,
            String fullName,
            String pictureUrl
    ) {}

    /**
     * Exactly one of `user` / `profile` is populated, per `outcome`.
     * Jackson is configured with non_null inclusion, so the unused fields
     * are absent from the JSON rather than present as nulls.
     */
    public record GoogleSignInResponse(
            GoogleSignInOutcome outcome,
            UserResponse user,
            GoogleProfile profile,
            /** On LINK_REQUIRED: the address to show in "log in to link
             *  your existing account". Echoing it is safe — the caller
             *  just proved they hold a Google token for it. */
            String email
    ) {
        public static GoogleSignInResponse success(UserResponse user) {
            return new GoogleSignInResponse(GoogleSignInOutcome.SUCCESS, user, null, null);
        }

        public static GoogleSignInResponse linkRequired(String email) {
            return new GoogleSignInResponse(GoogleSignInOutcome.LINK_REQUIRED, null, null, email);
        }

        public static GoogleSignInResponse registrationRequired(GoogleProfile profile) {
            return new GoogleSignInResponse(
                    GoogleSignInOutcome.REGISTRATION_REQUIRED, null, profile, null);
        }
    }

    /**
     * Completes the LINK_REQUIRED path: the same Google token, plus proof
     * of the existing account. The password is what makes this safe —
     * without it this endpoint would be the silent merge the outcome
     * exists to prevent.
     *
     * No email field, deliberately. WHICH account gets linked is decided
     * by the verified address inside the token, never by a value the
     * caller supplies alongside it — otherwise a caller holding a token
     * for their own address could aim the link at a different account and
     * the password would be the only thing standing in the way.
     */
    public record LinkGoogleRequest(String idToken, String password) {}
}
