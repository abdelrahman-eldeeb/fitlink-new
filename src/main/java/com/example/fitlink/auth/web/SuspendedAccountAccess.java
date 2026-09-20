package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.user.model.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.util.AntPathMatcher;

import java.util.List;
import java.util.function.Supplier;

/**
 * What a suspended account may still reach. A coach or gym (owner decision
 * 2026-09-19): the QR scanner, so their clients' existing packages and
 * memberships can be used, and the handful of calls that make a signed-in
 * screen possible at all. Every suspended client, coach and gym (2026-09-20):
 * its suspension appeals. A client gets those calls and no scanner; a
 * suspended admin is not signed in at all (AuthSessionService).
 *
 * <p>Allowlisted, not blocklisted. SecurityConfig applies {@link #manager()} as
 * its last rule, so every endpoint — including ones written after this — is
 * refused to a suspended session unless it is named below. Enforced in the
 * filter chain rather than in RoleGuard on purpose: RoleGuard has a report
 * mode that lets everything through, and this is not a rule to prove against
 * traffic first. 403, since it says nothing about any record.
 *
 * <p>Which scans the scanner then accepts is QrVerificationService's question
 * (SuspendedScannerPolicy): passes for an existing package (coach) or
 * membership (gym), and nothing while there are none.
 */
public final class SuspendedAccountAccess {

    private SuspendedAccountAccess() {}

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    /** Method and path. Exact paths; nothing here takes an id. */
    private static final List<String[]> ALLOWED = List.of(
            // Who am I — the app's boot call, and how it learns it is suspended.
            new String[] {"GET", "/api/auth/me"},
            // Suspended since when, until when, why, and is the scanner on.
            new String[] {"GET", "/api/auth/account-status"},
            // Signing out, and managing where the account is signed in.
            new String[] {"POST", "/api/auth/logout"},
            new String[] {"POST", "/api/auth/logout-all"},
            new String[] {"GET", "/api/auth/sessions"},
            // The scanner.
            new String[] {"POST", "/api/qr/verify"});

    /**
     * Appealing the suspension (owner decision 2026-09-20): every suspended
     * account that signs in — coach, gym and client — may read its appeals and
     * their replies, and send one. The reason itself is on account-status.
     */
    private static final List<String[]> APPEAL = List.of(
            new String[] {"GET", "/api/auth/suspension-appeals"},
            new String[] {"POST", "/api/auth/suspension-appeals"});

    /**
     * A suspended client signs in only to appeal (owner decision 2026-09-20).
     * Spelled out rather than derived from {@link #ALLOWED}: that list is the
     * scanner's, and whatever is added to it for the scanner is not a
     * client's.
     */
    private static final List<String[]> CLIENT_ALLOWED = List.of(
            new String[] {"GET", "/api/auth/me"},
            new String[] {"GET", "/api/auth/account-status"},
            new String[] {"POST", "/api/auth/logout"},
            new String[] {"POST", "/api/auth/logout-all"},
            new String[] {"GET", "/api/auth/sessions"});

    /** The coach's and gym's list: {@link #ALLOWED} and {@link #APPEAL}. */
    public static boolean allows(String method, String path) {
        return matches(ALLOWED, method, path) || matches(APPEAL, method, path);
    }

    /** The list for a suspended account of this role. A suspended admin never signs in; nothing for it. */
    public static boolean allows(UserRole role, String method, String path) {
        return switch (role) {
            case COACH, GYM_MANAGER -> allows(method, path);
            case CLIENT -> matches(CLIENT_ALLOWED, method, path) || matches(APPEAL, method, path);
            case ADMIN -> false;
        };
    }

    private static boolean matches(List<String[]> rules, String method, String path) {
        for (String[] rule : rules) {
            if (rule[0].equals(method) && MATCHER.match(rule[1], path)) return true;
        }
        return false;
    }

    /** A signed-in account whose status is SUSPENDED (a client, coach or gym — never an admin). */
    public static boolean isSuspended(Authentication authentication) {
        return authentication != null
                && authentication.getPrincipal() instanceof AuthenticatedUser me
                && me.suspended();
    }

    /**
     * {@code authenticated()}, and for a suspended account only the list above.
     * An anonymous caller is refused here as {@code authenticated()} refuses
     * it, which Spring answers with the 401 entry point.
     */
    public static AuthorizationManager<RequestAuthorizationContext> manager() {
        return (Supplier<Authentication> auth, RequestAuthorizationContext context) -> {
            Authentication a = auth.get();
            if (a == null || !a.isAuthenticated() || a instanceof AnonymousAuthenticationToken) {
                return new AuthorizationDecision(false);
            }
            if (!isSuspended(a)) return new AuthorizationDecision(true);
            HttpServletRequest request = context.getRequest();
            UserRole role = ((AuthenticatedUser) a.getPrincipal()).role();
            return new AuthorizationDecision(allows(role, request.getMethod(), request.getRequestURI()));
        };
    }
}
