package com.example.fitlink.common.config;

import com.example.fitlink.auth.web.OwnershipGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Puts the ownership guard in front of every API request.
 *
 * <p>Registered across {@code /api/**} rather than on chosen routes on purpose:
 * the guard's whole value is that it applies to endpoints nobody remembered to
 * think about, including ones not written yet. Narrowing it here would give
 * back exactly what it was built to provide.
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final OwnershipGuard ownershipGuard;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(ownershipGuard).addPathPatterns("/api/**");
    }
}
