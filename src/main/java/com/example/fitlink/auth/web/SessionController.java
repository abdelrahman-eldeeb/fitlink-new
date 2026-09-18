package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthSession;
import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.service.AuthSessionService;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.user.service.UserResponseMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * The session itself — who am I, and sign me out.
 *
 * <p>Issuing happens in {@code AuthController} alongside login, because a token
 * is only ever minted as the result of proving who you are. Everything here
 * needs a session already.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class SessionController {

    private final AuthSessionService sessionService;
    private final UserRepository userRepository;

    /**
     * The signed-in user, according to the server.
     *
     * <p>What the frontend calls on boot instead of trusting the copy of the
     * user it has in localStorage. That copy can be edited by anyone with dev
     * tools; this cannot, and it is also how a client discovers its session was
     * revoked while the tab was closed.
     */
    @GetMapping("/me")
    @Transactional(readOnly = true)
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal AuthenticatedUser me) {
        User user = userRepository.findById(me.userId()).orElseThrow();
        return ResponseEntity.ok(UserResponseMapper.toUserResponse(user));
    }

    /** Sign out on this device. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AuthenticatedUser me) {
        sessionService.revoke(me.sessionId(), "Signed out");
        return ResponseEntity.noContent().build();
    }

    /**
     * Sign out everywhere.
     *
     * <p>The thing a person reaches for when they think somebody else has their
     * password, so it must not spare the session making the request — that is
     * the one they are most likely holding on a device they no longer trust.
     */
    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutEverywhere(@AuthenticationPrincipal AuthenticatedUser me) {
        sessionService.revokeAllForUser(me.userId(), "Signed out of all devices");
        return ResponseEntity.noContent().build();
    }

    /** Where this account is currently signed in. Deliberately shows no tokens
     *  — only when and roughly from where, which is what makes an unexpected
     *  entry recognisable. */
    @GetMapping("/sessions")
    @Transactional(readOnly = true)
    public ResponseEntity<List<SessionSummary>> sessions(@AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(sessionService.liveSessionsFor(me.userId()).stream()
                .map(s -> new SessionSummary(
                        s.getId().equals(me.sessionId()),
                        s.getIssuedAt() == null ? null : s.getIssuedAt().toString(),
                        s.getLastUsedAt() == null ? null : s.getLastUsedAt().toString(),
                        s.getExpiresAt().toString(),
                        s.getUserAgent(),
                        s.getClientIp()))
                .toList());
    }

    public record SessionSummary(boolean current, String issuedAt, String lastUsedAt,
                                 String expiresAt, String userAgent, String clientIp) {}

    /**
     * The caller's address, as the servlet container resolved it. The login
     * throttle keys on this, so it must not be the leftmost X-Forwarded-For
     * entry, which the client writes itself (audit 2026-09-18, FL-18). Behind
     * the production proxy, Tomcat's RemoteIpValve (server.tomcat.remoteip.*)
     * replaces the remote address with the client the trusted proxy saw.
     */
    public static String clientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
