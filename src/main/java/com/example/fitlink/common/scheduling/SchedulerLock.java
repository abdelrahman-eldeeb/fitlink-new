package com.example.fitlink.common.scheduling;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.zip.CRC32;

/**
 * One instance runs each scheduled job, not all of them.
 *
 * <p>HANDOFF §0.2a 8. Every {@code @Scheduled} method runs on every instance,
 * because Spring's scheduler knows nothing about its peers. On one instance that
 * is invisible; on two, cash payments auto-confirm twice, suspensions lift
 * twice, and bookings auto-complete twice. Several of the jobs are idempotent
 * and survive it — {@code SlotGenerationScheduler} skips slots that exist,
 * {@code WaitlistExpiryScheduler} sets a status that is already set — but
 * {@code CashPaymentAutoConfirmScheduler} (and, until 2026-09-23, a booking
 * auto-completion job) reach the money paths, and "mostly idempotent" is not a property anybody
 * should have to re-verify per job on the day a second instance appears.
 *
 * <h2>Why a Postgres advisory lock rather than a lock table</h2>
 * The usual answer (ShedLock's) is a {@code scheduler_locks} table with a
 * {@code locked_until} lease, so a crashed holder does not block the job
 * forever. Postgres gives that away: a <b>session</b> advisory lock is released
 * automatically when the connection ends, however it ends. A killed instance
 * drops its TCP connection, the backend exits, the lock goes. No lease to tune,
 * no clock to trust, no table to migrate.
 *
 * <h2>Why the connection is held explicitly</h2>
 * A session advisory lock lives on <em>one connection</em>, so lock and unlock
 * must happen on the same one — and a pooled {@code JdbcTemplate} makes no such
 * promise between two calls. So this takes a connection from the pool and holds
 * it for the job's duration.
 *
 * <p>That costs one pooled connection per running job, which is the deliberate
 * trade. The alternative — a transaction-scoped {@code pg_try_advisory_xact_lock}
 * — would have to run the whole job inside one transaction, and that would
 * quietly destroy the per-item transactions two of these jobs depend on: the
 * auto-completion sweeps complete each booking in its own transaction precisely
 * so one failure does not roll back the rest (see §0.2a 9). Holding a connection
 * is cheaper than breaking that.
 *
 * <h2>When Redis arrives</h2>
 * §0.2.5 wants Redis for rate limiting, which is the same "per-instance state
 * that should be shared" problem. This is deliberately small enough to throw
 * away: one method, and the call sites are one line each.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SchedulerLock {

    private final DataSource dataSource;

    /**
     * Runs {@code job} if this instance can take the lock named {@code name},
     * and does nothing at all if another instance already holds it.
     *
     * <p>Skipping is the correct outcome, not a failure: these jobs are all
     * "sweep whatever is due", so the instance that did take the lock is already
     * doing this run's work, and the next tick comes round in minutes.
     *
     * @return true if the job ran here, false if another instance was running it
     */
    public boolean runExclusively(String name, Runnable job) {
        long key = keyFor(name);
        Connection connection = null;
        boolean held = false;
        try {
            connection = dataSource.getConnection();
            held = tryLock(connection, key);
            if (!held) {
                log.debug("Skipping '{}' — another instance holds the lock", name);
                return false;
            }
            job.run();
            return true;
        } catch (java.sql.SQLException ex) {
            // A scheduled job that cannot reach the database has nothing to do
            // anyway. Log and let the next tick retry rather than killing the
            // scheduler thread, which would stop this job for the process's life.
            log.error("Could not acquire the scheduler lock for '{}': {}", name, ex.getMessage());
            return false;
        } finally {
            if (connection != null) {
                // Unlock explicitly for the ordinary path so the lock is free
                // the moment the job ends rather than whenever the pool decides
                // to recycle the connection — a pool hands the same connection
                // back out with its session state, advisory locks included.
                if (held) unlockQuietly(connection, key, name);
                closeQuietly(connection);
            }
        }
    }

    private boolean tryLock(Connection connection, long key) throws java.sql.SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT pg_try_advisory_lock(?)")) {
            statement.setLong(1, key);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }

    private void unlockQuietly(Connection connection, long key, String name) {
        try (PreparedStatement statement = connection.prepareStatement("SELECT pg_advisory_unlock(?)")) {
            statement.setLong(1, key);
            statement.execute();
        } catch (java.sql.SQLException ex) {
            // Not fatal: closing the connection below ends the session, and
            // Postgres drops the session's advisory locks with it.
            log.warn("Could not release the scheduler lock for '{}': {}", name, ex.getMessage());
        }
    }

    private void closeQuietly(Connection connection) {
        try {
            connection.close();
        } catch (java.sql.SQLException ex) {
            log.warn("Could not return the scheduler-lock connection to the pool: {}", ex.getMessage());
        }
    }

    /**
     * A stable 64-bit key from the job's name.
     *
     * <p>CRC32 rather than {@code String.hashCode()}: the key has to mean the
     * same thing in every process, and {@code hashCode} is only contractually
     * stable within one JVM run. Two instances disagreeing about the key for one
     * job would each take a different lock and both run it, which is the exact
     * failure this class exists to prevent — and it would look like the class
     * simply not working.
     */
    static long keyFor(String name) {
        CRC32 crc = new CRC32();
        crc.update(name.getBytes(StandardCharsets.UTF_8));
        return crc.getValue();
    }
}
