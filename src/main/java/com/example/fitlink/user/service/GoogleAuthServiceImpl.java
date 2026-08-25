package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.user.dto.GoogleAuthDtos.GoogleProfile;
import com.example.fitlink.user.dto.GoogleAuthDtos.GoogleSignInResponse;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.model.OAuthAccount;
import com.example.fitlink.user.model.OAuthProvider;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.OAuthAccountRepository;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.user.service.GoogleTokenVerifier.GoogleIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * The account-linking rules for Google sign-in, kept out of the
 * controller so every branch is reachable from a plain unit test with
 * mocked repositories (see GoogleAuthServiceImplTest).
 *
 * WHY A NEW ACCOUNT IS NOT CREATED HERE, which is the one place this
 * departs from the integration spec. The spec's step 3 says "no match →
 * create a new users row + oauth_accounts row in one transaction". In
 * this codebase that row cannot be built from a Google token:
 * users.role is NOT NULL and there is no way to infer whether someone
 * is a CLIENT, a COACH or a GYM_MANAGER; and each role's registration
 * additionally requires data Google never supplies — a client's fitness
 * goals, a coach's certification PDF, specialties and training history.
 * Inventing a default role would quietly file every coach and gym
 * manager as a client.
 *
 * So sign-in returns REGISTRATION_REQUIRED with the verified profile,
 * and the existing registration endpoints finish the job — carrying the
 * same ID token, which is re-verified there. The account and its
 * oauth_accounts row are still created in one transaction; it just
 * happens in the registration call rather than this one. Nothing is
 * created from unverified input at either step.
 */
@Service
@RequiredArgsConstructor
public class GoogleAuthServiceImpl implements GoogleAuthService {

    private final GoogleTokenVerifier googleTokenVerifier;
    private final OAuthAccountRepository oauthAccountRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    // ── Sign-in ────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public GoogleSignInResponse signIn(String idToken) {
        GoogleIdentity identity = googleTokenVerifier.verify(idToken);

        // Step 2 — already linked. The fast path, and the only one that
        // does not care about the email at all: the subject is the
        // identity, so a user who changed their Gmail address still
        // lands on their own account.
        Optional<OAuthAccount> linked = oauthAccountRepository
                .findByProviderAndProviderUserId(OAuthProvider.GOOGLE, identity.subject());
        if (linked.isPresent()) {
            // Suspended accounts are returned rather than refused, exactly
            // as loginWithPassword does — the frontend renders the
            // suspension screen from status, and diverging here would
            // give Google users a different experience for the same state.
            return GoogleSignInResponse.success(
                    UserResponseMapper.toUserResponse(linked.get().getUser()));
        }

        // Beyond this point every branch reasons about the email, so an
        // unverified one is refused outright. Google will issue a token
        // whose address it has not confirmed, and accepting that would
        // let someone register a Google account against an address they
        // do not own and use it to claim the matching FitLink account.
        requireVerifiedEmail(identity);

        // Step 3 — an account already uses this address.
        Optional<User> byEmail = userRepository.findByEmail(identity.email());
        if (byEmail.isPresent()) {
            // NOT merged here. The caller proved they hold a Google token
            // for this address; they have not proved they own this
            // FitLink account. Those are different claims.
            return GoogleSignInResponse.linkRequired(identity.email());
        }

        // Step 4 — genuinely new. See the class comment for why this
        // hands off to registration instead of inserting a user.
        return GoogleSignInResponse.registrationRequired(new GoogleProfile(
                identity.email(), identity.fullName(), identity.pictureUrl()));
    }

    // ── Linking to an account that already exists ──────────────────────────────

    @Override
    @Transactional
    public UserResponse linkToExistingAccount(String idToken, String password) {
        GoogleIdentity identity = googleTokenVerifier.verify(idToken);
        requireVerifiedEmail(identity);

        // The target account comes from the token, never from the request.
        User user = userRepository.findByEmail(identity.email())
                .orElseThrow(() -> new ConflictException("Incorrect email or password."));

        if (user.getPasswordHash() == null) {
            // Reachable when the account was created through a DIFFERENT
            // Google identity that owns the same address, so there is no
            // password to prove ownership with. Vague would be unhelpful
            // rather than safe here: the caller already demonstrated they
            // hold a token for this address.
            throw new ConflictException(
                    "This account signs in with Google. Use the Google account it was "
                    + "created with, or set a password from your profile first.");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            // Same wording as loginWithPassword, so failing here reveals
            // nothing that endpoint would not have.
            throw new ConflictException("Incorrect email or password.");
        }

        oauthAccountRepository.findByUserIdAndProvider(user.getId(), OAuthProvider.GOOGLE)
                .ifPresent(existing -> {
                    throw new ConflictException(
                            "A Google account is already linked to this FitLink account.");
                });

        linkVerifiedIdentity(user, identity);
        return UserResponseMapper.toUserResponse(user);
    }

    // ── Registration hand-off ─────────────────────────────────────────────────

    @Override
    public GoogleIdentity verifyForRegistration(String idToken) {
        GoogleIdentity identity = googleTokenVerifier.verify(idToken);
        requireVerifiedEmail(identity);
        return identity;
    }

    @Override
    @Transactional
    public void linkVerifiedIdentity(User user, GoogleIdentity identity) {
        // Guards the reverse of the unique index: one Google account may
        // not end up on two FitLink users. The DB would reject it anyway
        // (uq_oauth_accounts_provider_user); catching it here turns a
        // constraint-violation stack trace into a sentence.
        oauthAccountRepository
                .findByProviderAndProviderUserId(OAuthProvider.GOOGLE, identity.subject())
                .ifPresent(existing -> {
                    throw new ConflictException(
                            "This Google account is already linked to another FitLink account.");
                });

        oauthAccountRepository.save(OAuthAccount.builder()
                .user(user)
                .provider(OAuthProvider.GOOGLE)
                .providerUserId(identity.subject())
                .email(identity.email())
                .build());

        // Transitional: users.google_id predates this table and the legacy
        // POST /api/auth/login still reads it. Kept in step so the two
        // cannot disagree while both exist. Once the frontend is fully on
        // real Google sign-in, that endpoint and this column both go.
        user.setGoogleId(identity.subject());
        userRepository.save(user);
    }

    private void requireVerifiedEmail(GoogleIdentity identity) {
        if (!identity.emailVerified() || identity.email() == null || identity.email().isBlank()) {
            throw new ConflictException(
                    "Your Google account's email address is not verified. "
                    + "Verify it with Google, then try again.");
        }
    }
}
