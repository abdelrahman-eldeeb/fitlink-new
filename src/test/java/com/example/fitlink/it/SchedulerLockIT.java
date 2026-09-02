package com.example.fitlink.it;

import com.example.fitlink.common.scheduling.SchedulerLock;
import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One instance runs each scheduled job, not all of them.
 *
 * <p>HANDOFF §0.2a 8. Every {@code @Scheduled} method ran on every instance,
 * because Spring's scheduler knows nothing about its peers — so on two
 * instances, cash payments auto-confirmed twice and bookings auto-completed
 * twice.
 *
 * <p>This is an integration test rather than a unit test for the usual reason:
 * the mechanism <em>is</em> a Postgres advisory lock, and a mock cannot have an
 * opinion about whether {@code pg_try_advisory_lock} actually excludes anybody.
 *
 * <p><b>Verified able to fail.</b> Make {@code tryLock} return true
 * unconditionally and {@code secondCallerIsTurnedAway} runs the job twice.
 */
class SchedulerLockIT extends IntegrationTestBase {

    @Autowired private SchedulerLock schedulerLock;

    @Test
    @DisplayName("while one instance holds a job's lock, another is turned away")
    void secondCallerIsTurnedAway() throws Exception {
        AtomicInteger runs = new AtomicInteger();
        CountDownLatch firstIsInside = new CountDownLatch(1);
        CountDownLatch secondHasTried = new CountDownLatch(1);

        Thread first = new Thread(() -> schedulerLock.runExclusively("it-job", () -> {
            runs.incrementAndGet();
            firstIsInside.countDown();
            try {
                // Hold the lock until the other caller has had its go. Without
                // this the two never overlap and the test proves nothing.
                secondHasTried.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        first.start();

        assertThat(firstIsInside.await(5, TimeUnit.SECONDS))
                .as("the first caller got the lock and is inside the job")
                .isTrue();

        boolean secondRan = schedulerLock.runExclusively("it-job", runs::incrementAndGet);
        secondHasTried.countDown();
        first.join(5_000);

        assertThat(secondRan)
                .as("turned away, which is the correct outcome — the other instance is doing this run")
                .isFalse();
        assertThat(runs.get())
                .as("the job body ran exactly once across both callers")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("a different job's lock is not blocked by this one")
    void differentJobsDoNotBlockEachOther() throws Exception {
        AtomicInteger runs = new AtomicInteger();
        CountDownLatch firstIsInside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Thread first = new Thread(() -> schedulerLock.runExclusively("it-job-a", () -> {
            firstIsInside.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        first.start();
        assertThat(firstIsInside.await(5, TimeUnit.SECONDS)).isTrue();

        boolean otherRan = schedulerLock.runExclusively("it-job-b", runs::incrementAndGet);
        release.countDown();
        first.join(5_000);

        assertThat(otherRan)
                .as("the lock is per job name, or one slow sweep would stall every other job")
                .isTrue();
        assertThat(runs.get()).isEqualTo(1);
    }

    /**
     * The lock has to be released when the job ends, or the job runs once and
     * never again — a failure mode strictly worse than the one being fixed,
     * and an easy one to ship, because the first run looks fine.
     */
    @Test
    @DisplayName("the lock is released afterwards, so the next tick can run")
    void lockIsReleasedAfterTheJob() {
        AtomicInteger runs = new AtomicInteger();

        assertThat(schedulerLock.runExclusively("it-job-repeat", runs::incrementAndGet)).isTrue();
        assertThat(schedulerLock.runExclusively("it-job-repeat", runs::incrementAndGet)).isTrue();

        assertThat(runs.get()).isEqualTo(2);
    }

    /**
     * A job that throws must still give the lock back. If it did not, one bad
     * sweep would disable that job until the process restarted.
     */
    @Test
    @DisplayName("a job that throws still releases the lock")
    void throwingJobReleasesTheLock() {
        try {
            schedulerLock.runExclusively("it-job-throws", () -> {
                throw new IllegalStateException("boom");
            });
        } catch (IllegalStateException expected) {
            // The lock's job is exclusion, not error handling — the exception
            // belongs to the caller, and each scheduler decides what to do with
            // it. What matters here is that the lock did not leak with it.
        }

        AtomicInteger runs = new AtomicInteger();
        assertThat(schedulerLock.runExclusively("it-job-throws", runs::incrementAndGet)).isTrue();
        assertThat(runs.get()).isEqualTo(1);
    }
}
