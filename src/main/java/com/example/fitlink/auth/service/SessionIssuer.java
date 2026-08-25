package com.example.fitlink.auth.service;

import com.example.fitlink.auth.web.SessionController;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Wraps "you are now signed in" into one shape, so every entry point — password,
 * Google, registration — hands back the same thing.
 *
 * <p>Kept separate from the sign-in services themselves because minting a
 * session is not their job: they establish who somebody is, this turns that into
 * a credential. It also keeps the servlet request out of the service layer,
 * which only needs it to record where a session was opened from.
 */
@Component
@RequiredArgsConstructor
public class SessionIssuer {

    private final AuthSessionService sessionService;
    private final UserRepository userRepository;

    /**
     * What every sign-in returns.
     *
     * @param token     the bearer credential, returned exactly once — the server
     *                  keeps only its hash and cannot reproduce it
     * @param expiresAt so the client can sign out gracefully rather than
     *                  discovering the expiry as a surprise 401 mid-action
     */
    public record AuthenticatedResponse(String token, String expiresAt, UserResponse user) {}

    @Transactional
    public AuthenticatedResponse issue(UserResponse user, HttpServletRequest request) {
        User entity = userRepository.findById(user.id())
                .orElseThrow(() -> new IllegalStateException("Signed in a user that does not exist."));
        var session = sessionService.issue(entity,
                request.getHeader("User-Agent"), SessionController.clientIp(request));
        return new AuthenticatedResponse(session.token(), session.expiresAt().toString(), user);
    }
}
