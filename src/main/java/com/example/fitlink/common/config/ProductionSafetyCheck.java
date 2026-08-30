package com.example.fitlink.common.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Refuses to start a production instance that still has a development bypass on.
 *
 * <h2>Why a boot failure and not a warning</h2>
 * Every switch checked here is one somebody turns on locally for a good reason
 * and then forgets. A warning in a log nobody reads is exactly how
 * {@code password-reset-expose-token} would reach production — and that one
 * flag hands any account to anyone who can name its email address. A refusal to
 * start is loud, immediate, and happens before the instance takes traffic. A
 * deployment that fails is a bad afternoon; a deployment that succeeds with
 * this on is an incident.
 *
 * <h2>Scope, stated honestly</h2>
 * This is a configuration check, not an audit. It proves the switches this
 * application knows about are set safely under the {@code prod} profile. It
 * cannot tell whether the profile is actually active on the deployed instance,
 * whether the platform's own settings agree, or whether a secret is strong — so
 * "boots in production" means "no known bypass is on", not "the deployment is
 * secure". The remaining deployment requirements are in
 * {@code SECURITY_ARCHITECTURE.md}.
 *
 * <h2>Why it runs before the application context</h2>
 * It began as an ordinary bean with {@code @PostConstruct}, and that was
 * wrong in a way only a real deployment rehearsal showed: bean creation order
 * decided who failed first. Booting the prod profile without a QR signing key
 * blew up inside {@code QrTokenService} several beans earlier, so the operator
 * got a nested {@code UnsatisfiedDependencyException} stack trace instead of
 * the checklist. The instance still refused to start — the safety property
 * held — but the message is most of the value, and it was being lost to
 * whichever bean happened to fail first.
 *
 * <p>As an {@link EnvironmentPostProcessor} it runs once the environment is
 * resolved and before any bean exists, so its list is always the first thing
 * reported. It is registered in {@code META-INF/spring.factories}, not by
 * component scanning — scanning has not happened yet at that point.
 *
 * <h2>The pairing that is easy to get half-right</h2>
 * {@code require-https} without {@code server.forward-headers-strategy} is
 * worse than neither. Behind Railway, TLS terminates at the proxy and reaches
 * the app as plain HTTP with the real scheme in {@code X-Forwarded-Proto}. If
 * Spring is not told to read that header it sees http, decides every request is
 * insecure, and redirects all of them — to a URL it also builds as http, which
 * redirects again. The symptom is a redirect loop on every endpoint, which
 * reads as a broken deployment rather than a security setting. So the two are
 * checked together, and neither is accepted alone.
 */
public class ProductionSafetyCheck implements EnvironmentPostProcessor {

    private static final Logger log = LoggerFactory.getLogger(ProductionSafetyCheck.class);

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment,
                                       SpringApplication application) {
        if (Arrays.asList(environment.getActiveProfiles()).contains("prod")) {
            verify(environment);
        }
    }

    /** Package-private and environment-taking so the tests can drive it directly. */
    static void verify(Environment env) {
        List<String> problems = new ArrayList<>();

        // ── development bypasses ───────────────────────────────────────────
        if (env.getProperty("fitlink.security.password-reset-expose-token",
                Boolean.class, false)) {
            problems.add("fitlink.security.password-reset-expose-token is ON — "
                    + "/api/auth/forgot-password would return reset tokens, so anyone "
                    + "who can name an email address could take that account.");
        }
        if ("report".equalsIgnoreCase(
                env.getProperty("fitlink.security.role-guard", "enforce"))) {
            problems.add("fitlink.security.role-guard is 'report' — role authorisation "
                    + "would be logged but not applied, so every endpoint would be open "
                    + "to every role.");
        }

        // ── transport ──────────────────────────────────────────────────────
        boolean requireHttps = env.getProperty(
                "fitlink.security.require-https", Boolean.class, false);
        String forwarded = env.getProperty("server.forward-headers-strategy", "");
        if (!requireHttps) {
            problems.add("fitlink.security.require-https is OFF — the application would "
                    + "serve plain HTTP.");
        }
        if (forwarded.isBlank()) {
            problems.add("server.forward-headers-strategy is unset. Behind a terminating "
                    + "proxy the app sees http and, with require-https on, redirects every "
                    + "request to a URL it also builds as http — a redirect loop on every "
                    + "endpoint. Set it to 'framework'.");
        }

        // ── CORS ───────────────────────────────────────────────────────────
        if (env.getProperty("fitlink.security.cors.allow-dev-origins",
                Boolean.class, true)) {
            problems.add("fitlink.security.cors.allow-dev-origins is ON — localhost, "
                    + "private-range and ngrok origins would be accepted by a production "
                    + "API.");
        }
        List<String> origins = originList(env);
        if (origins.isEmpty()) {
            problems.add("fitlink.security.cors.allowed-origins is empty — with the "
                    + "development patterns off, the deployed frontend's own writes would "
                    + "be refused as invalid CORS requests.");
        }
        for (String origin : origins) {
            if (origin.equals("*")) {
                problems.add("fitlink.security.cors.allowed-origins contains '*' — "
                        + "never correct for an authenticated API.");
            } else if (!origin.startsWith("https://")) {
                problems.add("fitlink.security.cors.allowed-origins contains a non-https "
                        + "origin: " + origin);
            }
        }

        // ── data and error surface ─────────────────────────────────────────
        String ddl = env.getProperty("spring.jpa.hibernate.ddl-auto", "");
        if (!ddl.equals("validate") && !ddl.equals("none")) {
            problems.add("spring.jpa.hibernate.ddl-auto is '" + ddl + "' — production "
                    + "must never let Hibernate alter the schema. Use 'validate'.");
        }
        if ("always".equalsIgnoreCase(
                env.getProperty("server.error.include-stacktrace", "never"))) {
            problems.add("server.error.include-stacktrace is 'always' — stack traces "
                    + "would be returned to callers.");
        }

        // ── secrets that must not be a committed default ───────────────────
        String qrKey = env.getProperty("fitlink.qr.signing-key", "");
        if (qrKey.isBlank()) {
            problems.add("fitlink.qr.signing-key is unset — QR credentials cannot be "
                    + "signed or verified.");
        } else if (qrKey.length() < 32) {
            problems.add("fitlink.qr.signing-key is shorter than 32 characters. "
                    + "Generate one with: openssl rand -base64 32");
        }

        if (!problems.isEmpty()) {
            String message = "Refusing to start: the 'prod' profile is active but "
                    + problems.size() + " setting(s) are unsafe.\n  - "
                    + String.join("\n  - ", problems)
                    + "\n\nThese are development conveniences. Fix the configuration "
                    + "rather than removing this check.";
            log.error(message);
            throw new IllegalStateException(message);
        }
        log.info("Production safety check passed: no known development bypass is enabled.");
    }

    private static List<String> originList(Environment env) {
        String raw = env.getProperty("fitlink.security.cors.allowed-origins", "");
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(o -> !o.isEmpty())
                .toList();
    }
}
