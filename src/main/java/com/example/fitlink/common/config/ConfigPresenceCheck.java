package com.example.fitlink.common.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Outside production: fail at startup, clearly, when the local secrets file is
 * missing or incomplete.
 *
 * <h2>What this replaces, and why it had to</h2>
 * {@code application.properties} used to import
 * {@code application-local.properties} without the {@code optional:} prefix,
 * precisely so a fresh clone failed loudly instead of booting with no database
 * password and failing later with something that looked like a network
 * problem. That instinct was right.
 *
 * <p>It was also, unnoticed, a hard production blocker. The file is gitignored,
 * so it is not in a built image, and a mandatory import of a resource that does
 * not exist stops the context before anything else runs — a deployed instance
 * could never have started, whatever environment variables were set. The
 * failure would have arrived at the first deploy looking like a build problem.
 *
 * <p>So the import became optional and the behaviour moved here, where it can
 * be scoped: {@code @Profile("!prod")} keeps the fast, clear local failure and
 * lets production take the same values from the environment. Production has its
 * own, stricter gate in {@link ProductionSafetyCheck}.
 */
@Component
@Profile("!prod")
@RequiredArgsConstructor
public class ConfigPresenceCheck {

    private final Environment env;

    /** Keys with no safe default, each named with what supplies it. */
    private static final List<String[]> REQUIRED = List.of(
            new String[]{"spring.datasource.password",
                    "the Postgres password for the local database"},
            new String[]{"fitlink.qr.signing-key",
                    "a QR signing key — generate one with: openssl rand -base64 32"});

    @PostConstruct
    void verify() {
        List<String> missing = new ArrayList<>();
        for (String[] key : REQUIRED) {
            String value = env.getProperty(key[0]);
            if (value == null || value.isBlank()) {
                missing.add(key[0] + "  (" + key[1] + ")");
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("""
                    Missing local configuration.

                    src/main/resources/application-local.properties is gitignored and \
                    absent or incomplete, and these keys have no safe default:

                      - %s

                    Create the file with those keys, or set them as environment \
                    variables, which outrank it. This check does not run under the \
                    'prod' profile, where the same values come from the platform's \
                    environment and ProductionSafetyCheck applies instead.""".formatted(
                    String.join("\n      - ", missing)));
        }
    }
}
