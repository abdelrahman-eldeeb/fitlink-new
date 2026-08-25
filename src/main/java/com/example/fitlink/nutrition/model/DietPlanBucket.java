package com.example.fitlink.nutrition.model;

/**
 * Which of the three lists a plan — or a grocery list, which buckets by the
 * same rule — shows up in. Never stored: derived from the day's date and
 * whether it was marked completed, exactly like the workout screens derive
 * their buckets from the booking's date and status.
 *
 * <p>Storing it would need a nightly job to walk yesterday's plans into UNUSED,
 * and every minute before that job ran would show the wrong bucket.
 */
public enum DietPlanBucket {
    /** Today or later, not yet marked done. Editable, completable, deletable. */
    UPCOMING,
    /** Marked done by the client — or logged by them for a day already past,
     *  which is a record of what they ate rather than a plan for it. */
    COMPLETED,
    /**
     * The day came and went without the plan being marked done. Terminal: the
     * bucket can never be left and the plan can never be completed after the
     * fact, because "I did follow it" stops being checkable once the day is
     * over. The content stays readable and can be copied onto a future day.
     */
    UNUSED
}
