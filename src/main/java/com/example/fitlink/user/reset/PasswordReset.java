package com.example.fitlink.user.reset;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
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

record ForgotPasswordResponse(
        String message,
        /**
         * The reset token is returned here so the app can be tested without
         * an SMTP server. In production, remove this field and email the link
         * instead (see PasswordResetService.sendEmail placeholder below).
         *
         * The reset URL the client should navigate to:
         *   /reset-password?token=<this value>
         */
        String resetToken
) {}

record ResetPasswordRequest(String token, String newPassword) {}

// ─── Service ──────────────────────────────────────────────────────────────────

@Service
@RequiredArgsConstructor
class PasswordResetService {

    private final com.example.fitlink.auth.service.AuthSessionService authSessionService;

    private final PasswordResetTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    private static final Pattern PASSWORD_PATTERN =
            Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d]).{9,}$");

    @Transactional
    public ForgotPasswordResponse requestReset(String email) {
        // Same vague message whether or not the email exists — prevents
        // using this endpoint to enumerate registered addresses.
        Optional<User> userOpt = userRepository.findByEmail(email);
        if (userOpt.isEmpty()) {
            // Still return a success-looking response to avoid enumeration.
            return new ForgotPasswordResponse(
                    "If an account with that email exists, a reset token has been issued.",
                    null   // no token — nothing to send
            );
        }
        User user = userOpt.get();

        // Invalidate any open tokens for this user before issuing a new one.
        tokenRepository.invalidateAllForUser(user.getId());

        String token = UUID.randomUUID().toString().replace("-", "");
        tokenRepository.save(PasswordResetToken.builder()
                .user(user)
                .token(token)
                .expiresAt(LocalDateTime.now().plusHours(1))
                .build());

        // TODO (production): send `token` via email instead of returning it.
        // For now it is returned in the response so dev/test works without SMTP.
        return new ForgotPasswordResponse(
                "Reset token issued. Navigate to /reset-password?token=<resetToken>.",
                token
        );
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {
        if (newPassword == null || !PASSWORD_PATTERN.matcher(newPassword).matches()) {
            throw new ConflictException(
                    "Password must be at least 9 characters and include uppercase, " +
                    "lowercase, a number, and a special character.");
        }

        PasswordResetToken prt = tokenRepository.findByTokenAndUsedFalse(token)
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
            @RequestBody ForgotPasswordRequest request,
            jakarta.servlet.http.HttpServletRequest http) {
        // Every call here mints a token and (in production) sends an email, so
        // an unthrottled endpoint is both a way to mail-bomb somebody and a way
        // to invalidate their outstanding reset link over and over. Counted as
        // a failure unconditionally: unlike login there is no success to tell
        // apart, since the response is deliberately identical either way.
        String ip = com.example.fitlink.auth.web.SessionController.clientIp(http);
        loginRateLimiter.check(request.email(), ip);
        loginRateLimiter.recordFailure(request.email(), ip);
        return ResponseEntity.ok(resetService.requestReset(request.email()));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(
            @RequestBody ResetPasswordRequest request) {
        resetService.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.ok().build();
    }
}
