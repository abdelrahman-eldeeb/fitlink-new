package com.example.fitlink.common.idempotency;

/**
 * Where a claimed key has got to.
 *
 * <p>Two states and no third. There is deliberately no FAILED: an attempt that
 * did not succeed releases its claim outright (the row is deleted), because a
 * client retrying after a failure wants the work done, not a stored copy of the
 * failure handed back forever. See {@link IdempotencyService#release}.
 */
public enum IdempotencyState {
    /** Claimed, still running. A duplicate arriving now is told to wait. */
    IN_PROGRESS,
    /** Finished, with the response stored. A duplicate arriving now replays it. */
    COMPLETED
}
