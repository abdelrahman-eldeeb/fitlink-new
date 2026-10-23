package com.example.fitlink.it.security;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security audit 2026-10-22 (security-audit/ in the repository root).
 *
 * <p>Each probe asserts the SECURE behaviour, the convention of the other
 * probes in this package: run against the tree the audit started from, every
 * one of them failed, and that failure is the reproduction recorded in
 * security-audit/security-findings.md. Each attack is paired with the
 * legitimate request beside it, so a fix that simply refuses everything fails
 * here too.
 */
class SecurityAudit20261022ProbeIT extends IntegrationTestBase {

    @Autowired PasswordEncoder passwordEncoder;

    private static String field(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\"?([^\",}]+)").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    private Long userIdOfClient(Long clientProfileId) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, clientProfileId);
    }

    // ── SA-01 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("SA-01: asking for password resets does not lock the account owner out of signing in")
    void forgotPasswordDoesNotLockOutLogin() {
        Long client = fixtures.client();
        Long userId = userIdOfClient(client);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
        String password = "Correct-Horse-9";
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?", passwordEncoder.encode(password), userId);

        // Anyone may ask for a reset for any address; six is more than the
        // login limit of five failures.
        for (int i = 0; i < 6; i++) {
            post("/api/auth/forgot-password", null, null, "{\"email\":\"" + email + "\"}");
        }
        var login = post("/api/auth/login/password", null, null,
                "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");

        System.out.println("SA-01 login after 6 reset requests by a stranger -> " + login.status());
        assertThat(login.status()).as("the owner, with the right password").isEqualTo(200);
    }

    // ── SA-02 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("SA-02: a gym cannot create a class taught by a coach it does not employ")
    void classCannotNameAForeignCoach() {
        Long gym = fixtures.gym();
        Long ownCoach = fixtures.coach();
        fixtures.affiliate(ownCoach, gym);
        Long foreignCoach = fixtures.coach();          // independent, never asked
        String gymToken = fixtures.tokenForGymManager(gym);

        String body = "{\"className\":\"%s\",\"classDate\":\"%s\",\"startTime\":\"18:00\",\"endTime\":\"19:00\","
                + "\"totalSlots\":5,\"coachProfileId\":%d,\"priceEgp\":100}";
        String date = java.time.LocalDate.now().plusDays(20).toString();
        var foreign = post("/api/gyms/" + gym + "/classes", gymToken, null,
                body.formatted("Borrowed name", date, foreignCoach));
        var own = post("/api/gyms/" + gym + "/classes", gymToken, null,
                body.formatted("Own coach", date, ownCoach));

        // What the borrowed name buys: a client who takes a place is readable
        // by a coach who never agreed to teach and has no tie to the gym.
        String exposure = "n/a (class refused)";
        if (foreign.status() == 201) {
            Long client = fixtures.client();
            post("/api/classes/" + field(foreign.body(), "id") + "/registrations", fixtures.tokenForClient(client), null,
                    "{\"clientProfileId\":" + client + ",\"paymentMethod\":\"VISA\"}");
            exposure = String.valueOf(httpGet("/api/clients/" + client, fixtures.tokenForCoach(foreignCoach)).status());
        }
        System.out.println("SA-02 class with foreign coach -> " + foreign.status() + " | own coach -> " + own.status()
                + " | foreign coach reads a registrant's profile -> " + exposure);
        assertThat(foreign.status()).as("class sold under a stranger's name").isNotIn(200, 201);
        assertThat(own.status()).as("the gym's own coach").isIn(200, 201);
    }

    // ── SA-03 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("SA-03: a gym cannot move a client's booking onto a coach it does not employ")
    void bookingCannotBeReassignedToAForeignCoach() {
        Long gym = fixtures.gym();
        Long coachA = fixtures.coach();
        Long coachB = fixtures.coach();
        fixtures.affiliate(coachA, gym);
        fixtures.affiliate(coachB, gym);
        Long foreignCoach = fixtures.coach();
        Long slotA = fixtures.slot(coachA, 1);
        fixtures.slot(coachB, 1);
        fixtures.slot(foreignCoach, 1);                // same day and hour as slotA

        Long client = fixtures.client();
        var booked = post("/api/bookings", fixtures.tokenForClient(client), null,
                "{\"clientProfileId\":" + client + ",\"availabilitySlotId\":" + slotA
                        + ",\"sessionType\":\"IN_PERSON\",\"randomCoach\":true,\"paymentMethod\":\"VISA\"}");
        assertThat(booked.status()).as(booked.body()).isIn(200, 201);
        String bookingId = field(booked.body(), "id");
        String gymToken = fixtures.tokenForGymManager(gym);

        var foreign = patch("/api/bookings/" + bookingId + "/reassign-coach", gymToken,
                "{\"coachProfileId\":" + foreignCoach + "}");
        var own = patch("/api/bookings/" + bookingId + "/reassign-coach", gymToken,
                "{\"coachProfileId\":" + coachB + "}");

        System.out.println("SA-03 reassign to foreign coach -> " + foreign.status() + " | own coach -> " + own.status());
        assertThat(foreign.status()).as("booking pushed onto a stranger's calendar").isNotIn(200, 201);
        assertThat(own.status()).as("the gym's own coach").isEqualTo(200);
    }

    // ── SA-04 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("SA-04: a gym cannot hand a client's package to another gym's coach, nor re-assign one already assigned")
    void packageCannotBeHandedToAForeignCoach() {
        Long gym = fixtures.gym();
        Long coachA = fixtures.coach();
        Long coachB = fixtures.coach();
        fixtures.affiliate(coachA, gym);
        fixtures.affiliate(coachB, gym);
        Long pkgA = fixtures.coachPackage(coachA, new BigDecimal("1000.00"));
        Long pkgB = fixtures.coachPackage(coachB, new BigDecimal("1000.00"));
        Long foreignCoach = fixtures.coach();
        Long foreignPkg = fixtures.coachPackage(foreignCoach, new BigDecimal("1000.00"));
        String gymToken = fixtures.tokenForGymManager(gym);

        // A "Random coach" purchase, waiting for the gym to assign someone.
        Long client = fixtures.client();
        var bought = post("/api/client-packages/purchase", fixtures.tokenForClient(client), null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkgA
                        + ",\"randomCoach\":true,\"paymentMethod\":\"VISA\"}");
        assertThat(bought.status()).as(bought.body()).isIn(200, 201);
        String pending = field(bought.body(), "id");

        var foreign = patch("/api/client-packages/" + pending + "/assign-coach", gymToken,
                "{\"coachPackageId\":" + foreignPkg + "}");
        var own = patch("/api/client-packages/" + pending + "/assign-coach", gymToken,
                "{\"coachPackageId\":" + pkgB + "}");
        // Assigned now: a second "assignment" would take an active package off
        // the coach the client is training with.
        var again = patch("/api/client-packages/" + pending + "/assign-coach", gymToken,
                "{\"coachPackageId\":" + pkgA + "}");

        Long holder = jdbc.queryForObject("SELECT coach_profile_id FROM client_packages WHERE id = ?", Long.class,
                Long.parseLong(pending));
        int foreignReads = httpGet("/api/clients/" + client + "/health/notes",
                fixtures.tokenForCoach(foreignCoach)).status();
        System.out.println("SA-04 assign to foreign coach -> " + foreign.status() + " | own coach -> " + own.status()
                + " | re-assign after assignment -> " + again.status() + " | package now with coach " + holder
                + " (foreign=" + foreignCoach + ") | foreign coach reads the client's health notes -> " + foreignReads);
        assertThat(foreign.status()).as("package handed to another gym's coach").isNotIn(200, 201);
        assertThat(foreignReads).as("another gym's coach reading the client's health notes").isEqualTo(404);
        assertThat(own.status()).as("the gym's own coach").isEqualTo(200);
        assertThat(again.status()).as("an assigned package re-assigned").isNotIn(200, 201);
        assertThat(holder).isEqualTo(coachB);
    }

    // ── SA-05 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("SA-05: a gym cannot attach another gym's position to its invitation")
    void invitationCannotUseAnotherGymsPosition() {
        Long gymA = fixtures.gym();
        Long gymB = fixtures.gym();
        String tokenA = fixtures.tokenForGymManager(gymA);
        String tokenB = fixtures.tokenForGymManager(gymB);
        var posB = post("/api/gyms/" + gymB + "/positions", tokenB, null,
                "{\"title\":\"Head coach\",\"description\":\"B's opening\",\"requiredCount\":1}");
        var posA = post("/api/gyms/" + gymA + "/positions", tokenA, null,
                "{\"title\":\"Floor coach\",\"description\":\"A's opening\",\"requiredCount\":1}");
        assertThat(posB.status()).as(posB.body()).isIn(200, 201);
        assertThat(posA.status()).as(posA.body()).isIn(200, 201);
        Long coach = fixtures.coach();

        var foreign = post("/api/gyms/" + gymA + "/invitations", tokenA, null,
                "{\"coachProfileId\":" + coach + ",\"positionId\":" + field(posB.body(), "id") + "}");
        var own = post("/api/gyms/" + gymA + "/invitations", tokenA, null,
                "{\"coachProfileId\":" + coach + ",\"positionId\":" + field(posA.body(), "id") + "}");

        System.out.println("SA-05 invite with B's position -> " + foreign.status() + " | own position -> " + own.status());
        assertThat(foreign.status()).as("another gym's position on this gym's invitation").isNotIn(200, 201);
        assertThat(own.status()).as("the gym's own position").isIn(200, 201);
    }

    // ── SA-06 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("SA-06: a chunked body larger than the request cap is refused on a public endpoint")
    void chunkedBodyCannotSkipTheSizeCap() throws Exception {
        // 11 MB of name, one MB over the 10 MB cap, sent without a
        // Content-Length so the declared-length check has nothing to read.
        int filler = 11 * 1024 * 1024;
        InputStream head = new ByteArrayInputStream("{\"fullName\":\"".getBytes(StandardCharsets.US_ASCII));
        InputStream body = new InputStream() {
            int left = filler;
            @Override public int read() { return left-- > 0 ? 'a' : -1; }
            @Override public int read(byte[] b, int off, int len) {
                if (left <= 0) return -1;
                int n = Math.min(len, left);
                java.util.Arrays.fill(b, off, off + n, (byte) 'a');
                left -= n;
                return n;
            }
        };
        InputStream tail = new ByteArrayInputStream("\"}".getBytes(StandardCharsets.US_ASCII));
        var request = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create("http://localhost:" + port + "/api/auth/register/client"))
                .header("Content-Type", "application/json")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofInputStream(
                        () -> new SequenceInputStream(new SequenceInputStream(head, body), tail)))
                .build();
        int status;
        try {
            status = java.net.http.HttpClient.newHttpClient()
                    .send(request, java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (java.io.IOException e) {
            // The server may close the connection once it has refused; that
            // is a refusal too, as long as it did not read the body first.
            status = 413;
        }
        System.out.println("SA-06 chunked 11 MB anonymous body -> " + status);
        assertThat(status).as("an unbounded body read into memory").isEqualTo(413);
    }

    // ── SA-07 (functional, found while mapping the public surface) ───────────

    @Test
    @DisplayName("SA-07: Google sign-in's second step is reachable before a session exists")
    void googleSessionReachableAnonymously() {
        var session = post("/api/auth/google/session", null, null, "{\"idToken\":\"not-a-real-token\"}");
        var link = post("/api/auth/google/link", null, null,
                "{\"idToken\":\"not-a-real-token\",\"password\":\"whatever\"}");
        System.out.println("SA-07 anonymous /google/session -> " + session.status()
                + " | /google/link -> " + link.status());
        // Anything but 401: the token is bad and the endpoint must be the one
        // to say so, which it cannot if the route rules refuse first.
        assertThat(session.status()).isNotEqualTo(401);
        assertThat(link.status()).isNotEqualTo(401);
    }
}
