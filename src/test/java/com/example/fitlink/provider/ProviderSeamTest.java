package com.example.fitlink.provider;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The rule Phase 8 exists to establish, made checkable.
 *
 * <p>Four interfaces are worth nothing if the next person under deadline
 * imports the Paymob SDK into {@code PaymentServiceImpl} because it was
 * quicker. The brief's requirement was never "integrate a provider" — it was
 * that integrating one later must not mean rewriting booking, class, package,
 * membership, penalty, escrow or ledger logic. That property is structural, so
 * a structural test is what defends it.
 *
 * <p>Reads source rather than bytecode deliberately: an import that a compiler
 * erased is still a decision somebody made and a reader will copy.
 *
 * <h2>Which half bites today, stated honestly</h2>
 * {@link #onlyInterfacesLeaveTheSeam} bites now: naming
 * {@code MockPaymentProvider} in {@code PaymentServiceImpl} compiles perfectly
 * well, and this is the only thing that objects. Checked by doing exactly that
 * and watching it fail.
 *
 * <p>{@link #noVendorSdkOutsideTheSeam} does <b>not</b> bite yet, and cannot:
 * with no SDK on the classpath, importing one fails to compile long before a
 * test runs — the compiler is the guard. It matters the moment somebody adds
 * the dependency, which is the moment the compiler stops objecting and this
 * becomes the only thing standing between a vendor type and a service class.
 * Written now because nobody adds a guard like this in the same commit as the
 * shortcut it would have caught.
 */
class ProviderSeamTest {

    private static final Path MAIN = Path.of("src/main/java");
    private static final String SEAM = "com/example/fitlink/provider/";

    /**
     * Package prefixes that belong to somebody else's service.
     *
     * <p>Guesses at what will one day be chosen — Paymob, an S3-compatible
     * client for R2, a mail or SMS vendor — plus Spring's own mail support,
     * which is the likeliest thing to be reached for first and is just as much
     * a vendor decision as the rest.
     */
    private static final List<String> VENDOR_PACKAGES = List.of(
            "com.paymob", "io.paymob",
            "com.stripe",
            "software.amazon.awssdk", "com.amazonaws",
            "com.sendgrid", "com.mailgun", "com.twilio",
            "jakarta.mail", "javax.mail", "org.springframework.mail");

    /**
     * Implementations. Business code depends on the interface; naming a
     * concrete provider outside the seam is the same mistake as importing the
     * SDK, one step later.
     */
    private static final List<String> CONCRETE_PROVIDERS = List.of(
            "MockPaymentProvider", "InMemoryStorageProvider",
            "UnconfiguredEmailProvider", "UnconfiguredSmsProvider");

    private record Violation(String file, String line) {}

    @Test
    @DisplayName("no vendor SDK is imported outside com.example.fitlink.provider")
    void noVendorSdkOutsideTheSeam() throws IOException {
        List<Violation> found = scan((file, line) ->
                line.startsWith("import ")
                        && VENDOR_PACKAGES.stream().anyMatch(v -> line.contains(v)));

        assertThat(found)
                .as("These belong behind a provider interface. Putting a vendor type in a "
                    + "service is what Phase 8 was built to prevent — see provider/package-info.")
                .isEmpty();
    }

    @Test
    @DisplayName("no concrete provider is named outside the seam — only the interfaces are")
    void onlyInterfacesLeaveTheSeam() throws IOException {
        List<Violation> found = scan((file, line) ->
                CONCRETE_PROVIDERS.stream().anyMatch(line::contains));

        assertThat(found)
                .as("Depend on PaymentProvider / StorageProvider / EmailProvider / SmsProvider. "
                    + "Naming an implementation pins the application to it, which is the thing "
                    + "the seam removes.")
                .isEmpty();
    }

    /** Sanity: a test that scans nothing proves nothing. */
    @Test
    @DisplayName("the scan actually reads the application's source")
    void scanCoversTheCodebase() throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            assertThat(files.filter(p -> p.toString().endsWith(".java")).count())
                    .isGreaterThan(300);
        }
    }

    private interface Offends {
        boolean test(Path file, String line);
    }

    /** Every main source file outside the seam, line by line. */
    private static List<Violation> scan(Offends offends) throws IOException {
        List<Violation> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String normalised = file.toString().replace('\\', '/');
                if (normalised.contains(SEAM)) continue;   // the seam may name them
                for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String line = raw.trim();
                    if (line.startsWith("*") || line.startsWith("//")) continue;   // prose
                    if (offends.test(file, line)) {
                        violations.add(new Violation(normalised, line));
                    }
                }
            }
        }
        return violations;
    }
}
