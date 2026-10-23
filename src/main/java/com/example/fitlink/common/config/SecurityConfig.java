package com.example.fitlink.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import com.example.fitlink.auth.web.SuspendedAccountAccess;
import com.example.fitlink.auth.web.TokenAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.ArrayList;
import java.util.List;

/**
 * Authentication and authorisation.
 *
 * <p>Until this landed the whole application was {@code permitAll()} and the
 * "session" was a value in localStorage — every endpoint took the caller's word
 * for who they were. Requests are now authenticated by a bearer token backed by
 * a row in {@code auth_sessions}, and identity comes from that row rather than
 * from an id in the URL.
 *
 * <h2>Deny by default</h2>
 * {@code anyRequest().authenticated()} is the last rule, so a new endpoint is
 * protected the moment it is written. Everything public is listed explicitly
 * above it, which is a short list that is easy to review — the opposite
 * arrangement means every forgotten endpoint is an open one.
 *
 * <h2>CSRF stays disabled, and that is correct here</h2>
 * CSRF exists because browsers attach cookies to cross-site requests
 * automatically. This API authenticates from an {@code Authorization} header,
 * which browsers never attach on their own, so a malicious page cannot ride an
 * existing session. Enabling CSRF tokens would add ceremony against an attack
 * the design already prevents. If authentication ever moves to cookies, this
 * decision must be revisited in the same commit.
 *
 * <h2>Headers</h2>
 * HSTS, frame-deny, and a restrictive referrer policy, so a token in a URL —
 * which should never happen, but this is defence in depth — is not leaked
 * onward by the browser.
 *
 * <h2>HTTPS</h2>
 * {@code fitlink.security.require-https} makes the application refuse plain
 * HTTP itself rather than trusting that something in front of it did. It is
 * off by default because dev runs on plain HTTP over a LAN address, and a
 * default that breaks every phone on the Wi-Fi would just be turned off again.
 *
 * <p>Turn it on in any deployed environment, together with
 * {@code server.forward-headers-strategy=framework} — behind a load balancer
 * the connection to the app is plain HTTP by design, and without that setting
 * Spring sees only that hop and redirects forever. The two belong together:
 * enabling forwarded headers where nothing strips them lets a caller claim
 * {@code X-Forwarded-Proto: https} for itself, so neither is a safe default
 * here.
 *
 * <p>This is the application's half. Terminating TLS and holding the
 * certificate remains deployment's, and no setting here can do it.
 *
 * <p>The PasswordEncoder bean is unchanged: BCrypt, slow by design and
 * self-salting, is still how passwords are hashed (see AuthServiceImpl).
 *
 * <p>The CORS config is unchanged and still required as long as the frontend
 * and backend sit on different origins. It controls which origins may READ a
 * response; the rules below control who may call anything at all.
 */
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    /**
     * Reachable without a session, and nothing else is.
     *
     * <p>Every entry is here for a reason that survives being asked "why can an
     * anonymous stranger call this?":
     * <ul>
     *   <li>the sign-in and registration routes — you cannot have a session
     *       before you have signed in;</li>
     *   <li>password reset, for the same reason;</li>
     *   <li>the OAuth provider callbacks, which are opened by Strava/Fitbit/
     *       Garmin redirecting a browser and carry no header of ours. They are
     *       protected instead by the single-use signed {@code state} parameter
     *       that OAuthStateService issues.</li>
     *   <li>two catalogue reads the signed-out screens render, in
     *       {@link #PUBLIC_READS} — GET only, so the writes beside them stay
     *       behind a session.</li>
     * </ul>
     */
    private static final String[] PUBLIC_ENDPOINTS = {
            "/api/auth/register/**",
            "/api/auth/login/**",
            "/api/auth/google",
            // Google sign-in's second steps, which the signed-out app calls
            // and which were left off this list, so sign-in could never finish
            // (security audit 2026-10-22, SA-07). Each verifies the Google ID
            // token against Google's keys and this client id; /link also
            // checks the account password, under the login limiter.
            "/api/auth/google/session",
            "/api/auth/google/link",
            "/api/auth/forgot-password",
            "/api/auth/reset-password",
            // Gym sign-up. The only write outside /api/auth that an anonymous
            // caller may make, and it creates an account awaiting admin
            // approval rather than anything usable.
            "/api/gyms/register",
            "/api/fitness/*/callback",
            // Strava's push events (phase_cf). Strava has no session and does
            // not sign events; StravaWebhookService re-reads every activity
            // from Strava with the owner's token before changing anything.
            "/api/fitness/strava/webhook",
            // WHOOP's push events (phase_cg). Unauthenticated, not unverified:
            // WhoopWebhookService refuses any delivery without WHOOP's HMAC
            // signature over a fresh timestamp and the raw body.
            "/api/fitness/whoop/webhook",
            // The payment gateway's callback. Public because a gateway has no
            // session and cannot be given one — its credential is the signature
            // over the body, checked by PaymentProvider.parseWebhook before the
            // handler acts on anything. "Public" here means unauthenticated,
            // not unverified.
            "/api/payments/webhook",
            "/error",
    };

    /**
     * GET-only reads a visitor needs before any account exists: the active
     * specialty names the client and coach sign-up forms offer, the welcome
     * slideshow's artwork, and the approved-gym directory coach sign-up picks
     * from. None carries anything an account owns. The directory is its own
     * narrow endpoint (id, name, city) precisely so that
     * {@code /api/gyms/search} — approval and rejection fields included — did
     * not have to be opened.
     *
     * <p>Exact paths, matched for GET alone. {@code PUT /api/hero-slides/{slot}}
     * and everything under {@code /api/admin/specialties} stay authenticated.
     *
     * <p>Both were {@code ANY} in RolePolicy but unlisted here, so
     * {@code anyRequest().authenticated()} answered a signed-out visitor with
     * 401 — and each screen, written to degrade quietly, hid the specialty
     * picker and fell back to gradients rather than saying anything. RoleGuard
     * and OwnershipGuard both pass anonymous requests through, so this list is
     * the only layer that decides it. {@code PublicCatalogueIT} holds it over
     * real HTTP.
     */
    private static final String[] PUBLIC_READS = {
            "/api/specialties",
            "/api/hero-slides",
            "/api/gyms/directory",
    };

    private final TokenAuthenticationFilter tokenAuthenticationFilter;

    /** See the class comment — off by default so local HTTP dev keeps working. */
    @org.springframework.beans.factory.annotation.Value(
            "${fitlink.security.require-https:false}")
    private boolean requireHttps;

    /**
     * The deployed frontend's origin(s), exact and comma-separated.
     *
     * <p>Empty in development, where the patterns below cover everything. A
     * deployment must set it: Cloudflare Pages serves the app from a fixed
     * https origin that matches none of the development patterns, so without
     * this every browser write from the real frontend is refused as an invalid
     * CORS request — reads would work and writes would not, which is the same
     * confusing half-failure the pattern list was written to end.
     */
    @org.springframework.beans.factory.annotation.Value(
            "${fitlink.security.cors.allowed-origins:}")
    private List<String> configuredOrigins;

    /**
     * The localhost / private-range / ngrok patterns.
     *
     * <p>On by default because that is what makes local work painless, and
     * turned off in production by {@code application-prod.properties}. They are
     * not catastrophic in production — no endpoint trusts an Origin, and
     * {@code allowCredentials} is off — but a private-range or ngrok origin
     * being accepted by a production API is a needless widening, and
     * ProductionSafetyCheck refuses to boot with them on.
     */
    @org.springframework.beans.factory.annotation.Value(
            "${fitlink.security.cors.allow-dev-origins:true}")
    private boolean allowDevOrigins;

    /**
     * Content-Security-Policy.
     *
     * <p>This API serves JSON, not documents, so a policy here is not defending
     * its own pages — the frontend is on Cloudflare Pages and carries its own.
     * What it does defend is everything the browser might be talked into doing
     * with a response from this origin: an error page, a redirect landing, or
     * anything an attacker gets reflected. {@code default-src 'none'} plus
     * {@code frame-ancestors 'none'} says this origin renders nothing and
     * frames into nothing, which is exactly true of an API and costs it
     * nothing.
     */
    @org.springframework.beans.factory.annotation.Value(
            "${fitlink.security.content-security-policy:"
            + "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'}")
    private String contentSecurityPolicy;

    /**
     * Permissions-Policy. Same reasoning: an API needs no camera, microphone,
     * geolocation or payment API, so it declines all of them rather than
     * inheriting whatever the browser default becomes.
     */
    @org.springframework.beans.factory.annotation.Value(
            "${fitlink.security.permissions-policy:"
            + "accelerometer=(), camera=(), geolocation=(), gyroscope=(), "
            + "magnetometer=(), microphone=(), payment=(), usb=()}")
    private String permissionsPolicy;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // See the class comment: header auth, not cookies, so CSRF is
                // structurally impossible rather than merely unguarded.
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                // No server-side HTTP session at all. The token is the session;
                // a JSESSIONID alongside it would be a second, cookie-borne way
                // in, and therefore a CSRF surface we just argued we do not have.
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Preflight carries no Authorization header by
                        // definition; refusing it breaks every browser write.
                        .requestMatchers(org.springframework.http.HttpMethod.OPTIONS, "/**").permitAll()
                        // The second dispatch that finishes a live event stream
                        // (SseEmitter). The request that opened it was already
                        // authorised; without this the finishing dispatch, which
                        // carries no token, is refused on a committed response.
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ASYNC).permitAll()
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_READS).permitAll()
                        // The administrative surface, including the QR admin
                        // dashboard, is separated by prefix precisely so this
                        // is one line rather than an audit of every handler.
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        // Creating admins lives under /api/auth, which does NOT
                        // match the pattern above — without this line any
                        // signed-in user could mint themselves an administrator.
                        .requestMatchers("/api/auth/admin/**").hasRole("ADMIN")
                        /*
                         * Adjudicating a dispute is an administrator's job that
                         * happens to live on a /api/disputes path, so neither
                         * pattern above catches it and ownership is the wrong
                         * question entirely — the person raising a dispute IS a
                         * party to it, so a party check would happily let them
                         * rule in their own favour. Resolving grants refunds and
                         * moves money out of a coach's or gym's balance; the
                         * queue of open disputes is equally an admin view.
                         */
                        .requestMatchers(org.springframework.http.HttpMethod.PATCH,
                                "/api/disputes/*/resolve").hasRole("ADMIN")
                        .requestMatchers(org.springframework.http.HttpMethod.GET,
                                "/api/disputes/open").hasRole("ADMIN")
                        // authenticated() — and a suspended coach or gym, who
                        // signs in only to keep the QR scanner, reaches the
                        // short allowlist in SuspendedAccountAccess and nothing
                        // else (owner decision 2026-09-19).
                        .anyRequest().access(SuspendedAccountAccess.manager()))
                // 401 with an empty body. The default is a redirect to a login
                // form, which an API client can only interpret as a confusing
                // 200 of HTML.
                .exceptionHandling(e -> e.authenticationEntryPoint(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .headers(h -> h
                        .frameOptions(f -> f.deny())
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true).maxAgeInSeconds(31_536_000))
                        .referrerPolicy(r -> r.policy(
                                org.springframework.security.web.header.writers
                                        .ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        // X-Content-Type-Options: nosniff is on by Spring's
                        // default and is left alone; these two are not.
                        .contentSecurityPolicy(csp -> csp.policyDirectives(contentSecurityPolicy))
                        .permissionsPolicyHeader(pp -> pp.policy(permissionsPolicy)))
                .addFilterBefore(tokenAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        if (requireHttps) {
            http.requiresChannel(c -> c.anyRequest().requiresSecure());
        }
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        /*
         * Patterns, not a fixed list of "http://localhost:517x".
         *
         * The old list broke every write from a phone in a way that looked
         * like it should have worked: a same-origin GET sends no Origin
         * header at all, so Spring never treats it as a CORS request and it
         * sails through — but a same-origin PATCH/POST/PUT/DELETE *always*
         * carries Origin. Served over a LAN IP or an ngrok tunnel, that
         * Origin wasn't on the list, so reads returned 200 and every write
         * returned 403. (The list also had a trailing slash on the
         * 192.168.8.254 entry, which no Origin header ever has, so that
         * entry could never match anything.)
         *
         * Nothing here relies on cookies — the session lives in localStorage
         * — so allowCredentials stays off and these patterns are safe.
         */
        List<String> allowedOrigins = new ArrayList<>();

        // A deployment's real origin(s). First, and independent of everything
        // below, so production works with the development patterns switched off.
        configuredOrigins.stream()
                .map(String::trim)
                .filter(o -> !o.isEmpty())
                .forEach(allowedOrigins::add);

        if (!allowDevOrigins) {
            config.setAllowedOriginPatterns(allowedOrigins);
            config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
            config.setAllowedHeaders(List.of("*"));
            UrlBasedCorsConfigurationSource restricted = new UrlBasedCorsConfigurationSource();
            restricted.registerCorsConfiguration("/**", config);
            return restricted;
        }

        allowedOrigins.addAll(List.of(
                "http://localhost:*",
                "http://127.0.0.1:*",
                "http://192.168.*:*",   // phone or laptop on the same Wi-Fi
                "http://10.*:*",
                "http://169.254.*:*"    // link-local, e.g. a direct cable link
        ));
        /*
         * The third private range, 172.16.0.0/12, was the one still missing -
         * and it is the range an iPhone Personal Hotspot hands out
         * (172.20.10.x). Tethered to a phone, the dev server was reached at
         * http://172.20.10.5:5173, that Origin matched nothing above, and
         * every POST came back 403 "Invalid CORS request" - which the login
         * screen could only render as "Could not log in."
         *
         * Enumerated rather than written as "http://172.*:*" so this stays
         * limited to the private block and does not quietly allow the public
         * 172.x internet.
         */
        for (int block = 16; block <= 31; block++) {
            allowedOrigins.add("http://172." + block + ".*:*");
        }
        allowedOrigins.addAll(List.of(
                "https://*.ngrok-free.dev",
                "https://*.ngrok-free.app",
                "https://*.ngrok.app",
                "https://*.ngrok.io"
        ));
        /*
         * The iOS app. Capacitor serves the web build from this fixed origin
         * on every iPhone, and it calls the API cross-origin through the
         * Cloudflare Tunnel — the tunnel's hostname is the *target*, never an
         * Origin, so it needs no entry. One exact origin, not a pattern.
         *
         * A development pattern like the rest for now: a production app would
         * need it in fitlink.security.cors.allowed-origins, which
         * ProductionSafetyCheck currently refuses as non-https — a decision
         * for when there is a production app.
         */
        allowedOrigins.add("capacitor://localhost");
        config.setAllowedOriginPatterns(allowedOrigins);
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
