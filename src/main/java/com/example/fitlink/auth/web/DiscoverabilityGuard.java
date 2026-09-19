package com.example.fitlink.auth.web;

import com.example.fitlink.common.util.Discoverability;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

/**
 * A suspended or unapproved coach or gym, addressed by id, is not found
 * (owner rule 2026-09-19) — the profile and every read under it.
 *
 * <p>Every GET naming a {@code coachProfileId} or {@code gymId}, not an
 * allowlist of the public ones: OwnershipGuard has already turned away
 * everyone but the owner, admin and (for some coach routes) the employing
 * gym from the private reads, and those are exactly the viewers
 * {@link Discoverability#mayView} lets through. So one rule covers the
 * public pages and anything added under them later, and costs the owner's
 * own screens nothing but a lookup.
 *
 * <p>Reads only. Writes to a suspended account — booking, buying — are
 * refused by SuspensionGate and ApprovalGate with their own reasons.
 *
 * <p>A client's history is reached through {@code /api/clients/{id}/…} and
 * {@code /api/bookings/…}, never through the coach or gym, so it is not
 * affected here.
 */
@Component
@RequiredArgsConstructor
public class DiscoverabilityGuard implements HandlerInterceptor {

    private final Discoverability discoverability;

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!"GET".equalsIgnoreCase(request.getMethod())) return true;
        Map<String, String> vars = (Map<String, String>) request.getAttribute(
                HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars == null) return true;
        Long coach = parse(vars.get("coachProfileId"));
        if (coach != null) discoverability.requireVisibleCoach(coach);
        Long gym = parse(vars.get("gymId"));
        if (gym != null) discoverability.requireVisibleGym(gym);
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
