package com.example.fitlink.auth.web;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.Field;
import java.lang.reflect.Type;
import java.util.List;

/**
 * The body half of DiscoverabilityGuard's write rule: a request body naming a
 * suspended coach, gym or client — or a slot, package, tier, booking or
 * membership one of them is party to — is refused as not found (owner rule
 * 2026-09-19, interactions).
 *
 * <p>OwnershipGuard and DiscoverabilityGuard never read a body, so without
 * this a coach's introduction ({@code {clientProfileId}}), a gym's invitation
 * ({@code {coachProfileId}}), a booking ({@code {availabilitySlotId}}) or a
 * purchase ({@code {coachPackageId}}) would each need its own check in its own
 * service. Here it is by field name, after the body is read and before the
 * handler runs: a new request type that names one of these is covered as soon
 * as it exists.
 *
 * <p>Suspension only. An unapproved coach named in a body is ApprovalGate's —
 * a gym assigning one gets that gate's own explanation, as before.
 */
@ControllerAdvice
@RequiredArgsConstructor
public class SuspendedPartyBodyAdvice extends RequestBodyAdviceAdapter {

    /** A counterparty being chosen: checked even on a roster route. */
    private static final List<String> CHOSEN = List.of(
            "coachProfileId", "gymId", "clientProfileId",
            "availabilitySlotId", "coachPackageId", "membershipTierId");

    /** Something already held, used again: skipped on any exempt route. */
    private static final List<String> HELD = List.of("bookingId", "clientPackageId", "clientMembershipId");

    private final SuspendedParties suspendedParties;

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
                                Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        if (body == null || !fromThisApp(body.getClass())) return body;
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return body;
        }
        HttpServletRequest request = attributes.getRequest();
        SuspendedParties.Exemption exemption = SuspendedParties.exemption(request);
        if (exemption == SuspendedParties.Exemption.EXIT) return body;

        String path = request.getRequestURI();
        for (String name : CHOSEN) check(body, name, path);
        if (exemption == null) {
            for (String name : HELD) check(body, name, path);
        }
        return body;
    }

    private void check(Object body, String name, String path) {
        Field field = ReflectionUtils.findField(body.getClass(), name);
        if (field == null) return;
        ReflectionUtils.makeAccessible(field);
        if (ReflectionUtils.getField(field, body) instanceof Number id) {
            suspendedParties.check(name, id.longValue(), path);
        }
    }

    /** Our own request types only — never a String, a Map or a list of them. */
    private static boolean fromThisApp(Class<?> type) {
        return type.getName().startsWith("com.example.fitlink.");
    }
}
