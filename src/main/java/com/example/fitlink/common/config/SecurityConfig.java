package com.example.fitlink.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;

/**
 * TEMPORARY - spring-boot-starter-security is on the classpath (pom.xml),
 * which auto-locks every single endpoint behind a generated login form the
 * moment the app starts, UNLESS something explicitly configures otherwise.
 * Without this class, every request to /api/** returns 401/redirects to a
 * login page - testing any controller would be impossible.
 *
 * This opens everything up while the real auth (Google OAuth + JWT, per
 * US-01a/b/c) isn't built yet. Once that exists, replace
 * .anyRequest().permitAll() with real rules (e.g. require a valid JWT for
 * everything except /api/auth/**).
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // CSRF protection is for browser form submissions with cookies -
                // not relevant for a stateless JSON API with no session, so it's
                // off rather than fighting it with every POST/PATCH/DELETE call.
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }
}