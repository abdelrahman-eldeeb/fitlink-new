package com.example.fitlink.auth.web;

import com.example.fitlink.common.util.Discoverability;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;
import java.util.Set;

/**
 * A suspended or unapproved coach or gym, addressed by id, is not found
 * (owner rule 2026-09-19) — the profile and every read under it — and since
 * the second rule that day, nobody does anything with a suspended account
 * either: every write addressed to one, or to a record it is party to, is
 * refused the same way.
 *
 * <p>Three rules, all keyed on the path's variable names so an endpoint added
 * later is covered without anyone remembering to:
 * <ol>
 *   <li>A {@code coachProfileId} or {@code gymId}, any method: not found unless
 *       {@link Discoverability#mayView} — admin, the account itself, a coach's
 *       employing gym. OwnershipGuard has already turned away everyone but
 *       those from the private routes and every write, so this costs the
 *       owner's own screens nothing but a lookup.</li>
 *   <li>A {@code clientProfileId}, any method: a suspended client is not found
 *       for anyone but admin and themselves — the coaches and gyms who could
 *       otherwise read or write under them included.</li>
 *   <li>Any other id on a write — a booking, a class, an inquiry, a waitlist
 *       place — is checked against the people it concerns
 *       ({@link SuspendedParties}). Reads by those ids are left alone: a
 *       client's history with a suspended coach still loads.</li>
 * </ol>
 * Ids a write carries in its body are SuspendedPartyBodyAdvice's; the ways out
 * of an existing relationship that protect somebody's money are listed in
 * {@link SuspendedParties#EXEMPT} and skip rules 2 and 3.
 */
@Component
@RequiredArgsConstructor
public class DiscoverabilityGuard implements HandlerInterceptor {

    /** Rules 1 and 2 answer for these; rule 3 does not ask about them again. */
    private static final Set<String> ACCOUNT_IDS = Set.of("coachProfileId", "gymId", "clientProfileId");

    private final Discoverability discoverability;
    private final SuspendedParties suspendedParties;

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Map<String, String> vars = (Map<String, String>) request.getAttribute(
                HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars == null) return true;
        Long coach = parse(vars.get("coachProfileId"));
        if (coach != null) discoverability.requireVisibleCoach(coach);
        Long gym = parse(vars.get("gymId"));
        if (gym != null) discoverability.requireVisibleGym(gym);

        if (SuspendedParties.exemption(request) != null) return true;
        Long client = parse(vars.get("clientProfileId"));
        if (client != null) discoverability.requireVisibleClient(client);

        if ("GET".equalsIgnoreCase(request.getMethod())) return true;
        String path = request.getRequestURI();
        for (Map.Entry<String, String> var : vars.entrySet()) {
            if (ACCOUNT_IDS.contains(var.getKey())) continue;
            Long id = parse(var.getValue());
            if (id != null) suspendedParties.check(var.getKey(), id, path);
        }
        return true;
    }

    /** Unparseable ids are left to the handler, which answers 400 as before. */
    private static Long parse(String raw) {
        if (raw == null) return null;
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
