package com.example.fitlink.user.controller;

import jakarta.validation.Valid;
import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.user.dto.GoogleAuthDtos.GoogleSignInRequest;
import com.example.fitlink.user.dto.GoogleAuthDtos.GoogleSignInResponse;
import com.example.fitlink.user.dto.GoogleAuthDtos.LinkGoogleRequest;
import com.example.fitlink.user.dto.UserDtos.PasswordLoginRequest;
import com.example.fitlink.user.dto.UserDtos.CreateAdminRequest;
import com.example.fitlink.user.dto.UserDtos.RegisterClientRequest;
import com.example.fitlink.user.dto.UserDtos.RegisterCoachRequest;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.service.AuthService;
import com.example.fitlink.user.service.GoogleAuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.example.fitlink.auth.service.LoginRateLimiter;
import com.example.fitlink.auth.service.SessionIssuer;
import com.example.fitlink.auth.service.SessionIssuer.AuthenticatedResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

/**
 * @RestController = @Controller + @ResponseBody: every method's return
 * value gets serialized straight to JSON (no separate view templates).
 * @RequestMapping("/api/auth") prefixes every endpoint in this class with
 * that path, so @PostMapping("/register/client") below actually means
 * POST /api/auth/register/client.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final GoogleAuthService googleAuthService;
    private final SessionIssuer sessionIssuer;
    private final LoginRateLimiter loginRateLimiter;
    private final com.example.fitlink.auth.service.CoachSignupLimiter coachSignupLimiter;
    private final AuditLog auditLog;

    /** US-01a. @Valid @RequestBody deserializes the incoming JSON into a
     *  RegisterClientRequest record automatically (Jackson, pulled in by
     *  spring-boot-starter-web, handles this). */
    @PostMapping("/register/client")
    public ResponseEntity<AuthenticatedResponse> registerClient(
            @Valid @RequestBody RegisterClientRequest request, HttpServletRequest http) {
        // 201 Created is the correct status for "a new resource now exists" -
        // not 200, which implies "here's something that already existed."
        // Signing in as part of registering saves an immediate second round
        // trip that could only ever succeed.
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sessionIssuer.issue(authService.registerClient(request), http));
    }

    /** US-01b */
    @PostMapping("/register/coach")
    public ResponseEntity<AuthenticatedResponse> registerCoach(
            @Valid @RequestBody RegisterCoachRequest request, HttpServletRequest http) {
        // Anonymous, and it uploads certificates R2 keeps: capped per address.
        String ip = com.example.fitlink.auth.web.SessionController.clientIp(http);
        coachSignupLimiter.check(ip);
        UserResponse coach = authService.registerCoach(request);
        coachSignupLimiter.recordSuccess(ip);
        // A coach signs in immediately even though their profile is PENDING —
        // they need a session in order to see that it is pending.
        return ResponseEntity.status(HttpStatus.CREATED).body(sessionIssuer.issue(coach, http));
    }

    /**
     * Real Google sign-in: the browser gets an ID token from Google
     * Identity Services and posts it here, where it is verified against
     * Google's keys before anything is looked up.
     *
     * Always 200 — the three outcomes (signed in / must link / must
     * register) are all normal results carried in the body, not errors.
     * A bad token is the error case, and that's a 409 from the verifier.
     */
    @PostMapping("/google")
    public ResponseEntity<GoogleSignInResponse> googleSignIn(
            @Valid @RequestBody GoogleSignInRequest request) {
        return ResponseEntity.ok(googleAuthService.signIn(request.idToken()));
    }

    /**
     * Exchanges a verified Google sign-in for a session.
     *
     * <p>Separate from {@code /google} because that endpoint has three possible
     * outcomes and only one of them means "signed in" — folding a token into a
     * response that might be LINK_REQUIRED would invite a client to use one that
     * was never issued.
     */
    @PostMapping("/google/session")
    public ResponseEntity<AuthenticatedResponse> googleSession(
            @Valid @RequestBody GoogleSignInRequest request, HttpServletRequest http) {
        GoogleSignInResponse result = googleAuthService.signIn(request.idToken());
        if (result.user() == null) {
            // Not an error the client can fix by retrying — it has to finish
            // linking or registering first, which /google already told it.
            throw new com.example.fitlink.common.exception.ConflictException(
                    "This Google account is not ready to sign in yet.");
        }
        return ResponseEntity.ok(sessionIssuer.issue(result.user(), http));
    }

    /**
     * Completes LINK_REQUIRED: attaches the Google identity to the
     * existing account, but only after its password is supplied. This is
     * the deliberate opposite of a silent merge.
     */
    @PostMapping("/google/link")
    public ResponseEntity<UserResponse> linkGoogle(@Valid @RequestBody LinkGoogleRequest request,
                                                   HttpServletRequest http) {
        // Throttled for the same reason as login: this endpoint verifies a
        // password, so leaving it open would just move the guessing here.
        // Keyed on the address alone — the request carries a Google token
        // rather than the email whose password is being checked.
        return ResponseEntity.ok(rateLimited(null, http,
                () -> googleAuthService.linkToExistingAccount(
                        request.idToken(), request.password())));
    }

    /** The email+password alternative to login() above - same idea, just a
     *  different lookup key when the account isn't using Google. */
    @PostMapping("/login/password")
    public ResponseEntity<AuthenticatedResponse> loginWithPassword(
            @Valid @RequestBody PasswordLoginRequest request, HttpServletRequest http) {
        return ResponseEntity.ok(sessionIssuer.issue(
                rateLimited(request.email(), http,
                        () -> authService.loginWithPassword(request.email(), request.password())),
                http));
    }

    /**
     * Runs a password check under the rate limiter.
     *
     * <p>Wrapped rather than pushed into the service because throttling is a
     * property of the endpoint, not of what it means to verify a password —
     * and because the limiter needs the caller's address, which has no business
     * reaching the service layer.
     *
     * <p>Only a ConflictException counts as a failure. That is the exception
     * the sign-in path throws for a wrong email or password; anything else is a
     * bug or an outage, and counting those would let a broken dependency lock
     * every user out of their account.
     */
    private UserResponse rateLimited(String email, HttpServletRequest http,
                                     java.util.function.Supplier<UserResponse> attempt) {
        String ip = com.example.fitlink.auth.web.SessionController.clientIp(http);
        loginRateLimiter.check(email, ip);
        try {
            UserResponse user = attempt.get();
            loginRateLimiter.recordSuccess(email);
            // Both sign-in paths funnel through here, so this is the one place
            // that sees every outcome of an authentication attempt.
            auditLog.record("auth.login.succeeded", "userId", user.id(), "ip", ip);
            return user;
        } catch (com.example.fitlink.common.exception.ConflictException e) {
            loginRateLimiter.recordFailure(email, ip);
            // The address is recorded on failure and the user id is not — there
            // is no confirmed user yet, and a run of failures against one
            // account or from one address is the thing worth being able to see.
            auditLog.record("auth.login.failed", "email", email, "ip", ip);
            throw e;
        }
    }

    /** Admin-only endpoint to create another admin account directly.
     *  No approval flow, no DOB/gender required - just email + password. */
    @PostMapping("/admin/admins")
    public ResponseEntity<UserResponse> createAdmin(@Valid @RequestBody CreateAdminRequest request) {
        return ResponseEntity.ok(authService.createAdmin(request));
    }
}
