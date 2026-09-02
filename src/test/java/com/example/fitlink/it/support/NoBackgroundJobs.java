package com.example.fitlink.it.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Delayed;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Stops the eight {@code @Scheduled} sweepers from running during the suite.
 *
 * <p>{@code FitlinkApplication} is {@code @EnableScheduling}, and a
 * {@code fixedRate} job fires once as soon as the context is up. Auto-completing
 * bookings, confirming stale cash and expiring waitlist offers are all writes,
 * and a write nobody asked for landing in the middle of a race is the kind of
 * flake that gets a suite disabled rather than fixed.
 *
 * <p>Replacing the {@code TaskScheduler} rather than mocking eight beans is the
 * smaller change and does not go stale: a ninth scheduler added later is
 * covered automatically. Spring Boot's own {@code taskScheduler} backs off
 * because it is {@code @ConditionalOnMissingBean}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class NoBackgroundJobs {

    @Bean
    TaskScheduler taskScheduler() {
        return new NeverRuns();
    }

    /** Accepts every task and runs none of them. */
    private static final class NeverRuns implements TaskScheduler {
        @Override public ScheduledFuture<?> schedule(Runnable task, Trigger trigger) {
            return CANCELLED;
        }
        @Override public ScheduledFuture<?> schedule(Runnable task, Instant startTime) {
            return CANCELLED;
        }
        @Override public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Instant startTime, Duration period) {
            return CANCELLED;
        }
        @Override public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Duration period) {
            return CANCELLED;
        }
        @Override public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Instant startTime, Duration delay) {
            return CANCELLED;
        }
        @Override public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Duration delay) {
            return CANCELLED;
        }
    }

    /** A handle to a task that was never submitted: already cancelled, never done. */
    private static final ScheduledFuture<Object> CANCELLED = new ScheduledFuture<>() {
        @Override public long getDelay(TimeUnit unit) { return 0; }
        @Override public int compareTo(Delayed other) { return 0; }
        @Override public boolean cancel(boolean mayInterruptIfRunning) { return false; }
        @Override public boolean isCancelled() { return true; }
        @Override public boolean isDone() { return true; }
        @Override public Object get() { return null; }
        @Override public Object get(long timeout, TimeUnit unit) { return null; }
    };
}
