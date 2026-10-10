package com.example.fitlink.common.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;

import java.time.DateTimeException;
import java.time.ZoneId;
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
 *
 * <h2>The one that is not a bypass</h2>
 * The timezone check is the odd one out: nothing is switched on, something is
 * simply never stated. Every stored time in this application is a
 * {@code timestamp without time zone} written from {@code LocalDateTime.now()},
 * so the whole schema means "local time in whatever zone the JVM happened to
 * have". That is consistent right up until the JVM's zone changes — and
 * deploying to a UTC host, which is the default nearly everywhere, changes it
 * by two or three hours against data already written in Cairo. Penalty
 * windows, the reminder job, the auto-completion cutoff, QR expiry and the
 * cash-confirm window all compare a stored {@code LocalDateTime} against
 * {@code now()}, so all of them move at once and none of them errors.
 *
 * <p>So the check is not "is this setting safe" but "does the deployment agree
 * with itself": the JVM's actual zone must equal the zone the configuration
 * says this deployment runs in. It compares rather than hard-codes Cairo,
 * because a second city is the scenario the comparison protects.
 *
 * <p><b>What this does not fix.</b> Pinning makes the system specified, not
 * timezone-correct. Egypt observes DST again, so one local hour a year does not
 * exist and one happens twice, and a slot in that hour is still ambiguous. The
 * real answer is {@code timestamptz} and {@code Instant} for everything
 * compared against {@code now()} — a migration across 105 columns, worth doing
 * deliberately if this ever serves a second city, not worth drifting into.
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
        verify(env, ZoneId.systemDefault());
    }

    /**
     * The zone is a parameter rather than a call to {@link ZoneId#systemDefault()}
     * inside the check, so a test can state the host's zone instead of inheriting
     * the machine it runs on. A check whose result depends on the developer's
     * laptop is not a check.
     */
    static void verify(Environment env, ZoneId systemZone) {
        List<String> problems = new ArrayList<>();

        // ── development bypasses ───────────────────────────────────────────
        if (env.getProperty("fitlink.security.password-reset-expose-token",
                Boolean.class, false)) {
            problems.add("fitlink.security.password-reset-expose-token is ON — "
                    + "/api/auth/forgot-password would return reset tokens, so anyone "
                    + "who can name an email address could take that account.");
        }
        if (env.getProperty("fitlink.payments.allow-simulated", Boolean.class, false)) {
            problems.add("fitlink.payments.allow-simulated is ON — FitLink Tokens could be "
                    + "bought through a payment gateway that takes no money, and spent on "
                    + "real bookings.");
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

        // ── time ───────────────────────────────────────────────────────────
        verifyTimeZone(env, systemZone, problems);

        // ── secrets that must not be a committed default ───────────────────
        String qrKey = env.getProperty("fitlink.qr.signing-key", "");
        if (qrKey.isBlank()) {
            problems.add("fitlink.qr.signing-key is unset — QR credentials cannot be "
                    + "signed or verified.");
        } else if (qrKey.length() < 32) {
            problems.add("fitlink.qr.signing-key is shorter than 32 characters. "
                    + "Generate one with: openssl rand -base64 32");
        }

        // ── Strava (phase_cf) ──────────────────────────────────────────────
        // Off is a valid production state (stored runs still show). Mock is
        // never one: it hands out fake tokens to anyone who presses Connect.
        if (env.getProperty("fitlink.fitness.strava.mock-enabled", Boolean.class, false)) {
            problems.add("fitlink.fitness.strava.mock-enabled is ON — Connect Strava would link "
                    + "an in-memory fake instead of Strava. Set STRAVA_MOCK_ENABLED=false.");
        }
        if (env.getProperty("fitlink.fitness.strava.enabled", Boolean.class, false)) {
            for (String key : List.of("client-id", "client-secret", "webhook-verify-token",
                    "webhook-subscription-id")) {
                if (env.getProperty("fitlink.fitness.strava." + key, "").isBlank()) {
                    problems.add("fitlink.fitness.strava." + key + " is unset but STRAVA_ENABLED "
                            + "is true — connecting or receiving Strava's webhooks would fail.");
                }
            }
        }

        // ── WHOOP / My Health (phase_cg) ───────────────────────────────────
        // Off is a valid production state (My Health says "not available
        // yet"). The DEV_ONLY mock never is: it shows invented health data.
        if (env.getProperty("fitlink.fitness.whoop.mock-enabled", Boolean.class, false)) {
            problems.add("fitlink.fitness.whoop.mock-enabled is ON — Connect WHOOP would show "
                    + "invented DEV_ONLY health data. Set WHOOP_MOCK_ENABLED=false.");
        }
        if (env.getProperty("fitlink.fitness.whoop.enabled", Boolean.class, false)) {
            for (String key : List.of("client-id", "client-secret")) {
                if (env.getProperty("fitlink.fitness.whoop." + key, "").isBlank()) {
                    problems.add("fitlink.fitness.whoop." + key + " is unset but WHOOP_ENABLED "
                            + "is true — connecting WHOOP and verifying its webhooks would fail.");
                }
            }
        }

        // ── file storage ───────────────────────────────────────────────────
        // Without R2 every upload is refused, so a missing key is a broken
        // product rather than a degraded one.
        for (String key : List.of("account-id", "access-key-id", "secret-access-key",
                "public-bucket", "private-bucket", "public-base-url")) {
            if (env.getProperty("fitlink.storage.r2." + key, "").isBlank()) {
                problems.add("fitlink.storage.r2." + key + " is unset — uploads (certificates, "
                        + "photos, banners) would all be refused.");
            }
        }
        String publicBase = env.getProperty("fitlink.storage.r2.public-base-url", "");
        if (!publicBase.isBlank() && !publicBase.startsWith("https://")) {
            problems.add("fitlink.storage.r2.public-base-url must be https.");
        }
        if (publicBase.contains(".r2.dev")) {
            problems.add("fitlink.storage.r2.public-base-url is an r2.dev address, which "
                    + "Cloudflare rate-limits and does not support for production. Connect a "
                    + "custom domain to the public bucket.");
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

    /**
     * Three ways a deployment can disagree with itself about what time it is,
     * each reported separately because the fix differs: the zone is unstated,
     * the JVM is in a different one, or the JVM and Jackson are in different
     * ones (stored times would then be local and serialized times would not).
     */
    private static void verifyTimeZone(Environment env, ZoneId systemZone,
                                       List<String> problems) {
        String configured = env.getProperty("fitlink.time-zone", "").trim();
        if (configured.isBlank()) {
            problems.add("fitlink.time-zone is unset — every stored time is a "
                    + "zone-less local time, so nothing records which zone that was. "
                    + "Set it (FITLINK_TIME_ZONE) to the zone the existing data is "
                    + "already in, and set the same value as TZ in the environment.");
            return;
        }

        ZoneId expected;
        try {
            expected = ZoneId.of(configured);
        } catch (DateTimeException e) {
            problems.add("fitlink.time-zone is '" + configured + "', which is not a "
                    + "zone Java knows. Use a tzdb region id such as 'Africa/Cairo'.");
            return;
        }

        if (!systemZone.equals(expected)) {
            problems.add("the JVM's default zone is '" + systemZone + "' but "
                    + "fitlink.time-zone says this deployment runs in '" + expected
                    + "'. Every stored time was written in the configured zone, so "
                    + "'is this booking within two hours of now' would be answered "
                    + (hoursBetween(systemZone, expected) == 0
                            ? "against a different calendar"
                            : "about " + hoursBetween(systemZone, expected)
                              + " hour(s) out")
                    + ". Set TZ=" + expected + " in the deployment environment.");
        }

        String jackson = env.getProperty("spring.jackson.time-zone", "").trim();
        if (!jackson.equals(configured)) {
            problems.add("spring.jackson.time-zone is "
                    + (jackson.isBlank() ? "unset" : "'" + jackson + "'")
                    + " but fitlink.time-zone is '" + configured + "' — times would be "
                    + "stored in one zone and serialized in another.");
        }
    }

    /** Only for the message: how far apart the two zones are right now. */
    private static long hoursBetween(ZoneId a, ZoneId b) {
        java.time.Instant now = java.time.Instant.now();
        return Math.abs(a.getRules().getOffset(now).getTotalSeconds()
                - b.getRules().getOffset(now).getTotalSeconds()) / 3600L;
    }

    private static List<String> originList(Environment env) {
        String raw = env.getProperty("fitlink.security.cors.allowed-origins", "");
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(o -> !o.isEmpty())
                .toList();
    }
}
