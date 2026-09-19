package com.example.fitlink.common.config;

import com.example.fitlink.auth.web.DiscoverabilityGuard;
import com.example.fitlink.auth.web.OwnershipGuard;
import com.example.fitlink.auth.web.RoleGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Puts the authorisation guards in front of every API request.
 *
 * <p>Registered across {@code /api/**} rather than on chosen routes on purpose:
 * the guard's whole value is that it applies to endpoints nobody remembered to
 * think about, including ones not written yet. Narrowing it here would give
 * back exactly what it was built to provide.
 *
 * <p>RoleGuard runs first. It answers the cheaper question — may an account of
 * this kind call this at all — from a table, with no repository call, so a
 * caller of the wrong kind never reaches the queries OwnershipGuard would run
 * to load the record. The two are complementary and neither replaces the
 * other; see {@link RolePolicy}.
 *
 * <p>DiscoverabilityGuard runs last: it is not authorisation but visibility —
 * a suspended or unapproved coach or gym is not found by anyone else, and
 * nothing is done with a suspended account or a record it is party to. Its
 * body half is SuspendedPartyBodyAdvice, which Spring applies by itself.
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final RoleGuard roleGuard;
    private final OwnershipGuard ownershipGuard;
    private final DiscoverabilityGuard discoverabilityGuard;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(roleGuard).addPathPatterns("/api/**");
        registry.addInterceptor(ownershipGuard).addPathPatterns("/api/**");
        registry.addInterceptor(discoverabilityGuard).addPathPatterns("/api/**");
    }
}
