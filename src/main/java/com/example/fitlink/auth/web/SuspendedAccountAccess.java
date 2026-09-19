package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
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
 * What a suspended coach or gym may still reach (owner decision 2026-09-19):
 * the QR scanner, so their clients' existing packages and memberships can be
 * used, and the handful of calls that make a signed-in screen possible at all.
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

    public static boolean allows(String method, String path) {
        for (String[] rule : ALLOWED) {
            if (rule[0].equals(method) && MATCHER.match(rule[1], path)) return true;
        }
        return false;
    }

    /** A signed-in account whose status is SUSPENDED (only coaches and gyms get this far). */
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
            return new AuthorizationDecision(allows(request.getMethod(), request.getRequestURI()));
        };
    }
}
