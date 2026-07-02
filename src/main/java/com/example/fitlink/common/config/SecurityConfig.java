package com.example.fitlink.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * TEMPORARY on the HttpSecurity authorization side - spring-boot-starter-
 * security is on the classpath, which auto-locks every endpoint behind a
 * generated login form unless something explicitly configures otherwise.
 * This opens everything up while real per-endpoint auth isn't built yet.
 *
 * The PasswordEncoder bean is NOT temporary - it's the real, permanent way
 * passwords get hashed before ever touching the database (see
 * AuthServiceImpl). BCrypt is the standard choice: slow by design
 * (resistant to brute-force) and self-salting, so two users with the same
 * password get completely different stored hashes.
 *
 * The CORS config is also NOT temporary, in the sense that it's always
 * needed as long as frontend and backend run on different ports/origins -
 * .anyRequest().permitAll() above controls AUTHORIZATION (who's allowed to
 * call an endpoint), but CORS is a completely separate browser-enforced
 * rule about which origins are allowed to even receive a response at all.
 * Without this, every fetch() call from the Vite dev server
 * (http://localhost:5173) to the backend (http://localhost:8080) gets
 * silently blocked by the browser before your controller code ever runs -
 * which is exactly the "Registration failed, try again" symptom with no
 * useful detail, since the frontend never gets a real response to read an
 * error message from.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        // Vite's default dev port is 5173, but it auto-increments
        // (5174, 5175...) if 5173 is already taken when you start it -
        // covering a small range here so a second terminal/tab doesn't
        // silently break this again.
        config.setAllowedOrigins(List.of(
                "http://localhost:5173",
                "http://localhost:5174",
                "http://localhost:5175",
                "http://127.0.0.1:5173"
        ));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
