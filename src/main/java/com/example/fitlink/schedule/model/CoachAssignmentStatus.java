package com.example.fitlink.schedule.model;

/** US-57d — where a coach stands on a class their gym assigned them to.
 *  Null on a class with no coach. There is no REJECTED value: rejecting
 *  clears {@code ClassSchedule.coachProfile} so the class drops off the
 *  coach's list and returns to the gym's pool for reassignment. */
public enum CoachAssignmentStatus {
    /** Assigned by the gym, awaiting the coach's answer. */
    PENDING,
    /** The coach accepted and is committed to running it. */
    ACCEPTED
}
