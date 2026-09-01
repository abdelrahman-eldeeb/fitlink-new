package com.example.fitlink.auth.web;

import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.user.model.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Optional;
import java.util.Set;

/**
 * Enforces {@link RolePolicy}: may an account of this kind call this endpoint?
 *
 * <h2>403 here, 404 in OwnershipGuard, and why they differ</h2>
 * OwnershipGuard answers with 404 on purpose — "that exists but is not yours"
 * confirms an id is real, which is the one thing worth hiding from somebody
 * walking through numbers. That reasoning does not carry over. A refusal here
 * says nothing about whether any particular record exists; it says a coach
 * cannot call a client-only endpoint, which is true of every id and therefore
 * leaks nothing. Returning 404 for it would only mislead the developer reading
 * the log, so this returns 403 — the distinction the security brief asks for in
 * so many words: do not use 404 to hide a legitimate role authorisation error.
 *
 * <h2>Order</h2>
 * Registered before OwnershipGuard. The role question is cheaper — a pattern
 * match against a table, no repository call — and answering it first means a
 * caller of the wrong kind never reaches the queries that load the record.
 *
 * <h2>Administrators</h2>
 * Short-circuited, exactly as in OwnershipGuard. Two classes disagreeing about
 * what an admin may do would be worse than either rule alone, and the
 * administrative surface is already pinned by route in SecurityConfig.
 *
 * <h2>The report mode, and when to use it</h2>
 * {@code fitlink.security.role-guard=report} logs every refusal and allows the
 * request through. It exists for one job: proving the table against real
 * traffic before a first deployment, where a rule that is wrong in the strict
 * direction would lock legitimate users out of a working feature. It is not the
 * default and must not be what production runs — {@code enforce} is the default
 * precisely so that leaving this alone is the safe outcome.
 */
@Component
public class RoleGuard implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RoleGuard.class);

    private final AuditLog auditLog;

    public RoleGuard(AuditLog auditLog) {
        this.auditLog = auditLog;
    }

    @Value("${fitlink.security.role-guard:enforce}")
    private String mode;

    /** Says so at boot, because a permissive mode nobody notices is the risk. */
    @jakarta.annotation.PostConstruct
    void warnIfNotEnforcing() {
        if (!enforcing()) {
            log.warn("SECURITY: fitlink.security.role-guard is '{}', not 'enforce' — "
                    + "role authorisation is being logged but NOT applied. "
                    + "This is for proving the policy against real traffic only.", mode);
        }
    }

    private boolean enforcing() {
        return !"report".equalsIgnoreCase(mode);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !(authentication.getPrincipal() instanceof AuthenticatedUser me)) {
            // Either the route rules already refused, or the endpoint is public.
            return true;
        }
        if (me.isAdmin()) return true;

        String method = request.getMethod();
        String path = request.getRequestURI();
        Optional<Set<UserRole>> allowed = RolePolicy.rolesFor(method, path);

        if (allowed.isEmpty()) {
            // Default-deny. An endpoint nobody wrote a rule for is refused
            // rather than waved through, so the failure surfaces in
            // development instead of shipping as a hole.
            return refuse(response, method, path, me,
                    "no role rule covers this endpoint");
        }
        if (!allowed.get().contains(me.role())) {
            return refuse(response, method, path, me, allowed.get().isEmpty()
                    ? "administrators only"
                    : "requires one of " + allowed.get());
        }
        return true;
    }

    private boolean refuse(HttpServletResponse response, String method, String path,
                           AuthenticatedUser me, String why) {
        if (!enforcing()) {
            log.warn("RoleGuard WOULD refuse {} {} for {} ({}) — {}",
                    method, path, me.userId(), me.role(), why);
            return true;
        }
        log.info("RoleGuard refused {} {} for {} ({}) — {}",
                method, path, me.userId(), me.role(), why);
        // An authorisation failure is a security event, not a 4xx to shrug at:
        // one is a misconfigured client, a run of them is someone probing.
        auditLog.record("authorization.denied",
                "userId", me.userId(), "role", me.role(),
                "method", method, "path", path, "reason", why);
        response.setStatus(HttpStatus.FORBIDDEN.value());
        return false;
    }
}
