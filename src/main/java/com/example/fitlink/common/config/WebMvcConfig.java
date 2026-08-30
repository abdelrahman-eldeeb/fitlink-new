package com.example.fitlink.common.config;

import com.example.fitlink.auth.web.OwnershipGuard;
import com.example.fitlink.auth.web.RoleGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Puts the two authorisation guards in front of every API request.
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
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final RoleGuard roleGuard;
    private final OwnershipGuard ownershipGuard;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(roleGuard).addPathPatterns("/api/**");
        registry.addInterceptor(ownershipGuard).addPathPatterns("/api/**");
    }
}
