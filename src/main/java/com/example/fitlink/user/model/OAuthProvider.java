package com.example.fitlink.user.model;

/**
 * Identity providers a user can sign in WITH — deliberately not the same
 * list as FitnessProviderType, which is about data we're allowed to read
 * on someone's behalf. Strava can prove you own a Strava account, but we
 * never let it prove who you are on FitLink; those are different trust
 * decisions and merging the enums would blur them.
 *
 * Apple lands here in a later batch (App Store review requires it once
 * any third-party sign-in exists), which is why this is an enum with one
 * value rather than a boolean on User.
 */
public enum OAuthProvider {
    GOOGLE
}
