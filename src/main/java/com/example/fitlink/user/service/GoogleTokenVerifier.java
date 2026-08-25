package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ConflictException;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;

/**
 * Turns a Google ID token into a trusted identity, or refuses.
 *
 * WHY THIS EXISTS AT ALL. What it replaces was
 * AuthController.login(googleId), which took a string from the client and
 * looked up the account it named. The frontend was generating that string
 * itself — "dev-<random uuid>" in localStorage — so it never carried any
 * proof of anything; anyone who learned another user's stored value could
 * sign in as them. Nothing below trusts a single client-supplied field.
 *
 * WHAT GoogleIdTokenVerifier CHECKS, all of which must pass:
 *   - the RS256 signature, against Google's published JWKS (it fetches and
 *     caches the keys, and re-fetches when Google rotates them)
 *   - `aud` equals our own client id, so a token minted for some other
 *     application cannot be replayed at us (audience confusion)
 *   - `iss` is accounts.google.com or https://accounts.google.com
 *   - `exp` has not passed
 *
 * This is exactly the list that is easy to get subtly wrong by hand — a
 * verifier that skips `aud` will happily accept a valid Google token
 * issued to an unrelated app, which is a complete authentication bypass.
 */
@Component
public class GoogleTokenVerifier {

    /**
     * The verified subset of the token we are willing to act on.
     *
     * `subject` is Google's `sub` claim: immutable for the life of the
     * Google account, and the only field safe to key an identity on.
     *
     * `emailVerified` is carried rather than assumed. Google can issue a
     * token whose email it has NOT verified, and treating that as proof
     * of address ownership is the classic path to taking over someone
     * else's account by signing up with their address.
     */
    public record GoogleIdentity(
            String subject,
            String email,
            boolean emailVerified,
            String fullName,
            String pictureUrl
    ) {}

    private final String clientId;
    private final GoogleIdTokenVerifier verifier;

    public GoogleTokenVerifier(@Value("${fitlink.oauth.google.client-id:}") String clientId) {
        this.clientId = clientId;
        // Built once: the underlying key store caches Google's JWKS and
        // refreshes it on rotation, so rebuilding per request would just
        // re-fetch keys on every sign-in.
        this.verifier = new GoogleIdTokenVerifier.Builder(
                new NetHttpTransport(), GsonFactory.getDefaultInstance())
                .setAudience(List.of(clientId))
                .build();
    }

    /** True when a client id is configured; false means Google sign-in is
     *  simply not set up on this deployment, which callers report as a
     *  clear 409 rather than as a verification failure. */
    public boolean isConfigured() {
        return clientId != null && !clientId.isBlank();
    }

    /**
     * @throws ConflictException if the token is absent, malformed, expired,
     *         issued to another audience, or fails signature validation.
     *         The message is deliberately identical for every one of those
     *         cases — telling a caller WHICH check failed helps nobody
     *         except someone probing the endpoint.
     */
    public GoogleIdentity verify(String idTokenString) {
        if (!isConfigured()) {
            throw new ConflictException(
                    "Google sign-in is not configured on this server.");
        }
        if (idTokenString == null || idTokenString.isBlank()) {
            throw new ConflictException("Google sign-in failed. Please try again.");
        }

        GoogleIdToken token;
        try {
            token = verifier.verify(idTokenString);
        } catch (GeneralSecurityException | IOException e) {
            // Note what is NOT logged: the token itself. It is a bearer
            // credential for as long as it is valid.
            throw new ConflictException("Google sign-in failed. Please try again.");
        } catch (RuntimeException e) {
            /*
             * verify() also throws unchecked. A token that isn't valid
             * base64 surfaces as IllegalArgumentException from Guava's
             * decoder, and without this branch it escaped as a raw 400
             * reading "BaseEncoding$DecodingException: Invalid input
             * length 5" — a different, library-shaped answer for a
             * malformed token than for a well-formed but invalid one.
             * That difference is exactly what a caller probing this
             * endpoint would measure, and it's the property the single
             * shared message above exists to deny them.
             */
            throw new ConflictException("Google sign-in failed. Please try again.");
        }
        if (token == null) {
            throw new ConflictException("Google sign-in failed. Please try again.");
        }

        GoogleIdToken.Payload payload = token.getPayload();
        return new GoogleIdentity(
                payload.getSubject(),
                payload.getEmail(),
                Boolean.TRUE.equals(payload.getEmailVerified()),
                (String) payload.get("name"),
                (String) payload.get("picture")
        );
    }
}
