package com.example.fitlink.it.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Base for the integration suite: a real Spring context over a real Postgres.
 *
 * <h2>Why this exists</h2>
 * Every other test in this repository runs over mocks. Three phases of
 * concurrency work now rest on database primitives — a conditional UPDATE
 * ({@code PaymentRepository.claimForRelease}), a {@code PESSIMISTIC_WRITE} read
 * ({@code findBy…ForUpdate}), an optimistic {@code @Version}
 * ({@code QrCredential}), and a partial unique index on {@code bookings} — and
 * a mock cannot tell you whether any of them holds. The unit tests model those
 * primitives and so prove the services are correct <em>given</em> them. These
 * tests are where the primitives themselves are put in front of Postgres.
 *
 * <h2>The trap these tests are written around</h2>
 * A {@code @Transactional} test would make all of this pass for the wrong
 * reason: one test transaction serialises every thread, so no race can happen
 * and every assertion holds trivially. So nothing here is transactional. Each
 * racing thread opens its own transaction through {@link #inTransaction}, which
 * is what production does — one request, one transaction — and is the only way
 * the interleaving under test is reachable at all.
 *
 * <h2>Keep them able to fail</h2>
 * Each concurrency test names, in its own javadoc, the single line to revert to
 * make it fail. That has been done once for each; a test that cannot fail is
 * worth nothing.
 */
// A real port, not MOCK. Most of these tests call services directly and would
// be happy with either, but the idempotency tests have to go over HTTP — the
// mechanism is a servlet filter, and a filter that is never invoked proves
// nothing. One web environment for the whole package keeps it to one Spring
// context rather than two.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("it")
@Import({NoBackgroundJobs.class, Fixtures.class, TestStorage.class})
public abstract class IntegrationTestBase {

    /** The only catalog this suite may touch. See {@link #assertThrowawayDatabase}. */
    private static final String THROWAWAY_CATALOG = "fitlink_it";

    @org.springframework.boot.test.web.server.LocalServerPort
    protected int port;

    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected Fixtures fixtures;
    @Autowired private com.example.fitlink.auth.service.CoachSignupLimiter coachSignupLimiter;
    @Autowired private PlatformTransactionManager transactionManager;

    /**
     * Empty every table, then put back the one row the ledger cannot work
     * without.
     *
     * <p>Truncating rather than rolling back is deliberate: these tests commit,
     * because a race between two transactions is only observable once they do.
     */
    @BeforeEach
    void resetDatabase() {
        assertThrowawayDatabase();
        // Every request here comes from 127.0.0.1; a sign-up cap left over from
        // another test would make this one fail for a reason it cannot see.
        coachSignupLimiter.reset();
        jdbc.execute("""
                DO $$
                DECLARE stmt text;
                BEGIN
                    SELECT 'TRUNCATE TABLE '
                           || string_agg(format('%I.%I', schemaname, tablename), ', ')
                           || ' RESTART IDENTITY CASCADE'
                      INTO stmt
                      FROM pg_tables WHERE schemaname = 'public';
                    EXECUTE stmt;
                END $$;
                """);
        // Every card payment credits this row and every scan debits it, so it
        // has to exist before any money moves. It is schema, not data, as far
        // as the application is concerned — the baseline dump is structure-only
        // and does not carry it.
        jdbc.update("INSERT INTO platform_account (id, credit_balance, updated_at) "
                + "VALUES (1, 0, now())");
    }

    /**
     * Refuse to run against anything but the throwaway database.
     *
     * <p>{@link #resetDatabase} truncates all 78 tables. One wrong JDBC URL —
     * a stale environment variable, a property that did not override the one in
     * {@code application.properties} — and that runs against the developer's
     * own database instead. This is the check that makes that impossible, and
     * it is the reason the URL is asserted rather than merely configured.
     */
    private void assertThrowawayDatabase() {
        String catalog = jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<String>)
                connection -> connection.getCatalog());
        if (!THROWAWAY_CATALOG.equals(catalog)) {
            throw new IllegalStateException(
                    "The integration suite truncates every table, so it refuses to run against '"
                    + catalog + "'. Expected the throwaway database '" + THROWAWAY_CATALOG
                    + "' — see src/test/resources/application-it.properties.");
        }
    }

    // ── running a race ───────────────────────────────────────────────────────

    /** What one racing thread came back with: a value, or the failure instead. */
    public record Attempt<T>(T value, Throwable error) {
        public boolean succeeded() { return error == null; }
    }

    /**
     * Runs {@code task} on {@code threads} threads released on the same
     * instant.
     *
     * <p>The barrier matters. Submitting work to a pool and hoping it overlaps
     * makes a race that fires occasionally look like one that never fires; the
     * threads have to be lined up and let go together for the interleaving to
     * be likely rather than lucky.
     *
     * <p>Failures are captured rather than thrown: losing a race is the
     * expected outcome for all but one thread, and which exception the loser
     * gets is part of what these tests assert.
     */
    protected <T> List<Attempt<T>> race(int threads, Callable<T> task) {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CyclicBarrier gate = new CyclicBarrier(threads);
            List<Future<Attempt<T>>> futures = new ArrayList<>(threads);
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    gate.await(20, TimeUnit.SECONDS);
                    try {
                        return new Attempt<>(task.call(), null);
                    } catch (Throwable t) {
                        return new Attempt<T>(null, t);
                    }
                }));
            }
            List<Attempt<T>> results = new ArrayList<>(threads);
            for (Future<Attempt<T>> future : futures) {
                try {
                    results.add(future.get(60, TimeUnit.SECONDS));
                } catch (Exception e) {
                    throw new IllegalStateException("A racing thread never finished — "
                            + "a deadlock or a lock wait that never returned.", e);
                }
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * One transaction, per call — which is what a request gets.
     *
     * <p>{@code REQUIRES_NEW} is stated rather than assumed. These threads
     * carry no transaction of their own, so it changes nothing today; it is
     * here so that adding {@code @Transactional} to a test later fails loudly
     * instead of silently serialising the race it was meant to provoke.
     */
    protected <T> T inTransaction(Supplier<T> work) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> work.get());
    }

    protected void inTransaction(Runnable work) {
        inTransaction(() -> {
            work.run();
            return null;
        });
    }

    // ── talking to the running application ───────────────────────────────────

    /** A response, reduced to the two things these tests assert on. */
    public record HttpReply(int status, String body) {}

    /**
     * One POST, with an optional {@code Idempotency-Key}.
     *
     * <p>Hand-rolled on {@link java.net.http.HttpClient} rather than
     * TestRestTemplate because these tests care about the exact status of a
     * non-2xx — 409 and 422 are the answers under test — and a template that
     * throws or rewrites them gets in the way.
     */
    protected HttpReply post(String path, String token, String idempotencyKey, String json) {
        var builder = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(json));
        // A null token sends no Authorization header at all — an anonymous
        // caller, not one presenting the string "null".
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (idempotencyKey != null) {
            builder.header("Idempotency-Key", idempotencyKey);
        }
        return send(builder.build());
    }

    /** One DELETE, for the same reason as {@link #post}. */
    protected HttpReply delete(String path, String token) {
        return send(java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + token)
                .DELETE()
                .build());
    }

    /** One PATCH, for the same reason as {@link #post}. */
    protected HttpReply patch(String path, String token, String json) {
        return send(java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + token)
                .method("PATCH", java.net.http.HttpRequest.BodyPublishers.ofString(json == null ? "" : json))
                .build());
    }

    /** One GET, for the same reason as {@link #post}. */
    protected HttpReply httpGet(String path, String token) {
        var builder = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create("http://localhost:" + port + path)).GET();
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return send(builder.build());
    }

    /**
     * One client for every request. A new HttpClient per call starts its own
     * selector thread that outlives the call; a few thousand calls in one
     * forked JVM ran macOS out of native threads (pthread_create EAGAIN) and
     * killed the fork mid-suite. HttpClient is thread-safe, so race() shares it.
     */
    private static final java.net.http.HttpClient HTTP = java.net.http.HttpClient.newHttpClient();

    private HttpReply send(java.net.http.HttpRequest request) {
        String path = request.uri().getPath();
        try {
            var response = HTTP.send(
                    request, java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(response.statusCode(), response.body());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Request to " + path + " failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted calling " + path, e);
        }
    }

    /** How many of a race's attempts came back without an exception. */
    protected static <T> long successes(List<Attempt<T>> attempts) {
        return attempts.stream().filter(Attempt::succeeded).count();
    }
}
