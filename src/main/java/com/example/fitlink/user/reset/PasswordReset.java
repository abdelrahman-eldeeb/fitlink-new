package com.example.fitlink.user.reset;

import jakarta.validation.Valid;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.provider.email.EmailProvider;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

// ─── Entity ───────────────────────────────────────────────────────────────────

@Entity
@Table(name = "password_reset_tokens")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
class PasswordResetToken {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, unique = true, length = 64)
    private String token;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    @Builder.Default
    private Boolean used = false;

    @Column(name = "created_at", updatable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}

// ─── Repository ───────────────────────────────────────────────────────────────

interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByTokenAndUsedFalse(String token);

    /** Invalidate all previous unused tokens for this user before issuing a new one. */
    @Modifying
    @Query("UPDATE PasswordResetToken t SET t.used = true WHERE t.user.id = :userId AND t.used = false")
    void invalidateAllForUser(@Param("userId") Long userId);
}

// ─── DTOs ─────────────────────────────────────────────────────────────────────

record ForgotPasswordRequest(String email) {}

/**
 * @param message   deliberately identical for every outcome — see
 *                  {@link PasswordResetService#requestReset}
 * @param resetToken <b>null in any real deployment.</b> Populated only when
 *                  {@code fitlink.security.password-reset-expose-token} is
 *                  explicitly switched on, which is a local-development
 *                  affordance and nothing else: an endpoint that hands the
 *                  reset token to whoever asks is account takeover by request.
 *                  The field is kept rather than deleted so the dev path has
 *                  somewhere to put the token, and so its absence in a
 *                  production response is visible rather than implicit.
 */
record ForgotPasswordResponse(
        String message,
        String resetToken
) {}

record ResetPasswordRequest(String token, String newPassword) {}

// ─── Delivery ─────────────────────────────────────────────────────────────────

/**
 * How a reset token reaches the person who asked for it.
 *
 * <p>Split out as a seam because it is the one piece that is genuinely
 * missing: there is no SMTP anywhere in this application (see HANDOFF §6).
 * Wiring real mail means providing another implementation of this interface
 * whose {@link #isConfigured()} returns true — no change to the service, the
 * controller, or the enumeration-safe response shape.
 */
interface PasswordResetDelivery {

    /**
     * Whether this deployment can actually get a token to a user.
     *
     * <p>The service refuses to mint a token when nothing can deliver it.
     * Minting one anyway would invalidate the user's previous link, write a
     * row nobody can use, and let the app claim it sent an email it cannot
     * send.
     */
    boolean isConfigured();

    void deliver(User user, String token, String resetUrl);
}

/**
 * Reset over email — whatever email turns out to be.
 *
 * <p>This is the change Phase 8 makes to password reset, and it is smaller than
 * it looks: the seam was already here, and all that was missing was something
 * to put behind it. It now defers to {@link EmailProvider}, so wiring a mail
 * provider makes password reset work with no further edit here, in the service,
 * in the controller, or in the enumeration-safe response shape.
 *
 * <p>Until one is wired {@code EmailProvider.isConfigured()} is false, this
 * reports false, and the endpoint answers 503 — the behaviour §6d describes,
 * reached through one more layer of indirection that buys the rest of the
 * application a mail channel too.
 *
 * <p>It deliberately does <em>not</em> log the token. A token in a log file is
 * a smaller leak than a token in an HTTP response, but it is still a
 * credential sitting in plain text wherever logs are shipped, and "we only
 * logged it" is how that ends up somewhere it should not be.
 */
@org.springframework.stereotype.Component
@lombok.RequiredArgsConstructor
class EmailPasswordResetDelivery implements PasswordResetDelivery {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(EmailPasswordResetDelivery.class);

    private final EmailProvider email;

    @Override
    public boolean isConfigured() {
        return email.isConfigured();
    }

    @Override
    public void deliver(User user, String token, String resetUrl) {
        if (!email.isConfigured()) {
            // Reachable only if a caller ignored isConfigured(). Refusing
            // loudly beats sending nothing quietly.
            log.warn("Password reset requested for user {} but no email provider is configured; "
                    + "nothing was sent.", user.getId());
            return;
        }
        // The link, not the token: what the user needs is something to click,
        // and keeping the bare token out of the message body means one less
        // place it exists in the clear.
        email.send(user.getEmail(), "Reset your FitLink password",
                "Someone asked to reset the password for this FitLink account.\n\n"
                + "Open this link to choose a new one:\n" + resetUrl + "\n\n"
                + "If it was not you, nothing has changed and you can ignore this.");
    }
}

// ─── Service ──────────────────────────────────────────────────────────────────

@Service
@RequiredArgsConstructor
class PasswordResetService {

    private final com.example.fitlink.auth.service.AuthSessionService authSessionService;

    private final PasswordResetTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetDelivery delivery;

    /**
     * Off by default, and the default is the only safe one — see
     * {@link #requestReset}. Switch it on for local development, where there
     * is no mail server and the alternative is being unable to test the flow
     * at all. Anything reachable from outside localhost must leave it off.
     */
    @org.springframework.beans.factory.annotation.Value(
            "${fitlink.security.password-reset-expose-token:false}")
    private boolean exposeTokenInResponse;

    @org.springframework.beans.factory.annotation.Value(
            "${fitlink.frontend.base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    /** One message for every outcome. See {@link #requestReset}. */
    private static final String GENERIC_MESSAGE =
            "If an account with that email exists, a password reset link has been sent.";

    private static final Pattern PASSWORD_PATTERN =
            Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d]).{9,}$");

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(PasswordResetService.class);

    /**
     * Says so loudly at boot, because the whole risk of this flag is somebody
     * setting it once for local testing and never noticing it followed them
     * into a deployed environment.
     */
    @jakarta.annotation.PostConstruct
    void warnIfTokenExposureEnabled() {
        if (exposeTokenInResponse) {
            log.warn("SECURITY: fitlink.security.password-reset-expose-token is ON — "
                    + "/api/auth/forgot-password returns reset tokens in its response. "
                    + "This is for local development only; anyone who can name an email "
                    + "address can take that account. Turn it off before deploying.");
        }
    }

    /**
     * The response is byte-for-byte identical whatever happens: account found,
     * account absent, token issued, token not issued.
     *
     * <h2>What was wrong before</h2>
     * The two branches claimed to be enumeration-safe and were not. A missing
     * account returned "If an account with that email exists…" with a null
     * token; a real one returned "Reset token issued. Navigate to…" with the
     * token in the body. Either half of that pair — the message or the
     * presence of the field — tells an unauthenticated caller whether an
     * address is registered, which is the exact thing the comment said it
     * prevented.
     *
     * <p>And the token itself was handed back over HTTP on a <b>public</b>
     * endpoint, so anyone who could name an email address could take the
     * account: ask for the token, then post it to /reset-password. That is not
     * a shortcut around missing SMTP, it is a credential vending machine, and
     * it is the reason nothing here mints a token unless something can
     * actually deliver it.
     */
    @Transactional
    public ForgotPasswordResponse requestReset(String email) {
        if (!delivery.isConfigured() && !exposeTokenInResponse) {
            // Nothing can reach the user, so there is nothing honest to do.
            // 503 rather than a cheerful lie: the frontend already shows its
            // own "check your email" screen, and letting it say that when no
            // mail exists trains people to wait for something never coming.
            // Uniform for every caller, so it leaks nothing either.
            throw new com.example.fitlink.common.exception.ServiceUnavailableException(
                    "Password reset is unavailable. Please contact support.");
        }

        Optional<User> userOpt = userRepository.findByEmail(email);
        if (userOpt.isPresent()) {
            User user = userOpt.get();

            // Invalidate any open tokens for this user before issuing a new one.
            tokenRepository.invalidateAllForUser(user.getId());

            String token = UUID.randomUUID().toString().replace("-", "");
            // Only the hash is kept (security audit 2026-10-22, SA-14): a
            // read of this table must not be a list of live reset links. The
            // same treatment sessions and OAuth states already get.
            tokenRepository.save(PasswordResetToken.builder()
                    .user(user)
                    .token(sha256Hex(token))
                    .expiresAt(LocalDateTime.now().plusHours(1))
                    .build());

            String resetUrl = frontendBaseUrl + "/reset-password?token=" + token;
            if (delivery.isConfigured()) {
                delivery.deliver(user, token, resetUrl);
            }
            if (exposeTokenInResponse) {
                // The local-dev path, and the only one that ever returns a
                // token. Note it still returns the same message as every other
                // outcome, so turning the flag on cannot accidentally become
                // the shape production relies on.
                return new ForgotPasswordResponse(GENERIC_MESSAGE, token);
            }
        }

        return new ForgotPasswordResponse(GENERIC_MESSAGE, null);
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {
        if (newPassword == null || !PASSWORD_PATTERN.matcher(newPassword).matches()) {
            throw new ConflictException(
                    "Password must be at least 9 characters and include uppercase, " +
                    "lowercase, a number, and a special character.");
        }

        PasswordResetToken prt = (token == null ? Optional.<PasswordResetToken>empty()
                : tokenRepository.findByTokenAndUsedFalse(sha256Hex(token)))
                .orElseThrow(() -> new ConflictException(
                        "Invalid or expired reset token. Please request a new one."));

        if (prt.getExpiresAt().isBefore(LocalDateTime.now())) {
            prt.setUsed(true);
            tokenRepository.save(prt);
            throw new ConflictException("Reset token has expired. Please request a new one.");
        }

        User user = prt.getUser();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);

        prt.setUsed(true);
        tokenRepository.save(prt);

        // Everyone signed in as this account is signed out, including whoever
        // prompted the reset. A password change that leaves the thief's session
        // working has locked nobody out of anything — which is the entire
        // reason the user did this.
        authSessionService.revokeAllForUser(user.getId(), "Password was changed");
    }

    private static String sha256Hex(String value) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}

// ─── Controller ───────────────────────────────────────────────────────────────

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
class PasswordResetController {

    private final PasswordResetService resetService;
    private final com.example.fitlink.auth.service.LoginRateLimiter loginRateLimiter;

    @PostMapping("/forgot-password")
    public ResponseEntity<ForgotPasswordResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            jakarta.servlet.http.HttpServletRequest http) {
        // Every call here mints a token and (in production) sends an email, so
        // an unthrottled endpoint is both a way to mail-bomb somebody and a way
        // to invalidate their outstanding reset link over and over. Every call
        // counts — there is no success to tell apart, since the response is
        // deliberately identical either way — but in its own buckets, never
        // the login ones (SA-01: five of these used to lock the owner out).
        String ip = com.example.fitlink.auth.web.SessionController.clientIp(http);
        loginRateLimiter.checkAndRecordResetRequest(request.email(), ip);
        return ResponseEntity.ok(resetService.requestReset(request.email()));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request) {
        resetService.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.ok().build();
    }
}
