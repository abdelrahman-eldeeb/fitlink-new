package com.example.fitlink.qr.controller;

import jakarta.validation.Valid;
import com.example.fitlink.qr.dto.QrDtos.VerifyRequest;
import com.example.fitlink.qr.dto.QrDtos.VerifyResponse;
import com.example.fitlink.qr.service.QrVerificationService;
import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.user.model.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

/**
 * The public verification endpoint — deliberately the only one, and deliberately
 * separate from anything administrative.
 *
 * <p>It does exactly one thing and returns almost nothing. There is no endpoint
 * here to look a credential up, list them, or ask whether one exists: the only
 * way to learn anything about a credential is to present it, and presenting it
 * is rate-limited and audited. An attacker with a token and this URL can find
 * out whether it works. That is all, and that is the point.
 *
 * <p>The token travels in the request body, never the path or query string.
 * URLs end up in access logs, browser history, proxy caches and Referer
 * headers; a credential in any of those has leaked. The QR image carries no
 * URL at all (see QrPayload): the only caller is the signed-in in-app scanner,
 * which posts what its camera read.
 */
@RestController
@RequiredArgsConstructor
public class QrVerificationController {

    private static final Set<UserRole> SCANNER_ROLES = Set.of(UserRole.COACH, UserRole.GYM_MANAGER);

    private final QrVerificationService verificationService;

    /**
     * Present a scanned token.
     *
     * <p>The scanner is {@code me} — the session behind the request — and the
     * {@code scannerUserId} the body used to carry is now ignored entirely. That
     * field was the single largest hole in the QR design: anyone who could reach
     * this endpoint could claim to be the gym manager and settle any credential
     * they had photographed, because nothing checked the claim. Now the identity
     * is a row in {@code auth_sessions} that the caller had to hold a token for,
     * so the authorisation check in QrCredentialService finally means something.
     */
    @PostMapping("/api/qr/verify")
    public ResponseEntity<VerifyResponse> verify(@Valid @RequestBody VerifyRequest request,
                                                 @AuthenticationPrincipal AuthenticatedUser me,
                                                 HttpServletRequest http) {
        // Checked here as well as in RolePolicy, on purpose. RoleGuard waves
        // every administrator through and has a report mode that waves everyone
        // through; a scan moves money, so who may hold a scanner is not left to
        // an interceptor that can be switched off. Only a coach or a gym
        // manager scans — an admin revokes or regenerates from the QR dashboard.
        if (me == null || !SCANNER_ROLES.contains(me.role())) {
            verificationService.refuseScannerRole(me == null ? null : me.userId(),
                    me == null ? null : me.role(), clientIp(http), http.getHeader("User-Agent"));
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        VerifyResponse response = verificationService.verifyAndSettle(
                request.token(), me.userId(),
                clientIp(http), http.getHeader("User-Agent"));

        // A refusal is a 200 with a refusing body, not a 4xx — except for rate
        // limiting, where the status code is the point. Uniform codes give an
        // attacker one less thing to sort responses by, and the scanner UI
        // renders the body either way.
        HttpStatus status = "TOO_MANY_ATTEMPTS".equals(response.status())
                ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.OK;
        return ResponseEntity.status(status).body(response);
    }

    /**
     * Best-effort caller address, for rate limiting and the audit trail.
     *
     * <p>X-Forwarded-For is client-controllable — anyone can send one — so this
     * is evidence, not identity. It is good enough for spotting a burst and
     * useless as an access control, which is why nothing here decides
     * authorisation from it. Behind a real proxy this should be narrowed to the
     * hop the proxy actually appended.
     */
    private String clientIp(HttpServletRequest request) {
        // Not the leftmost X-Forwarded-For entry: that one is whatever the
        // client wrote, so a limiter keyed on it could be dodged per request
        // (audit 2026-09-18, FL-18). In production Tomcat's RemoteIpValve
        // (server.tomcat.remoteip.*) resolves the real client from the headers
        // its trusted proxy appended and puts it here.
        return request.getRemoteAddr();
    }
}
