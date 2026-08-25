package com.example.fitlink.workout.model;

/**
 * Where a client's request for a workout plan stands. Two values, not the
 * three {@code DietPlanRequestStatus} carries: there is no DECLINED because a
 * coach who doesn't want to write a plan simply doesn't, and the session goes
 * ahead regardless. Nothing is being held open that a refusal would need to
 * release.
 */
public enum WorkoutPlanRequestStatus {
    /** Waiting on the coach. Shows as a badge on their booking card. */
    PENDING,
    /** A plan for that booking now exists — set by the write path, never by
     *  hand, so the request and the plan can't disagree. */
    FULFILLED
}
