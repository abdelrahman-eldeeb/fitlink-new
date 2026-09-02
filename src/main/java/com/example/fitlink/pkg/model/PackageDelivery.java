package com.example.fitlink.pkg.model;

/**
 * How a package's sessions may be delivered.
 *
 * <p>Replaces the {@code isOnline} boolean, which could only say "one or the
 * other". A client who wanted to train in the gym some weeks and over video
 * others had to buy two packages — and could not, because a client may hold
 * only one active package per coach.
 *
 * <p>{@link #BOTH} is <b>independent coaches only</b>, and that is a rule about
 * who owns the sale rather than an arbitrary restriction. A gym-affiliated
 * coach's in-person packages are placed by the gym, on the gym's floor and on
 * the gym's revenue share; their online packages are their own. One package
 * spanning both would be half the gym's and half the coach's, with no answer to
 * who sold it or how a session splits. An independent coach has no such seam.
 */
public enum PackageDelivery {

    IN_PERSON,
    ONLINE,
    /** Either format, from one pool of credits, chosen per session. */
    BOTH;

    /** Whether a session delivered this way can be paid for by this package. */
    public boolean covers(boolean sessionIsOnline) {
        return this == BOTH || (sessionIsOnline ? this == ONLINE : this == IN_PERSON);
    }

    /**
     * The legacy {@code isOnline} answer, for responses the frontend still
     * reads. {@code BOTH} reports false — an unrecognising client showing it as
     * in-person understates what the package covers, which is the harmless way
     * round.
     */
    public boolean isOnlineOnly() {
        return this == ONLINE;
    }
}
