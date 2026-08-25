package com.example.fitlink.fitness.model;

/**
 * The third-party services a user can connect as a data source. Distinct
 * from {@link com.example.fitlink.user.model.OAuthProvider}: these prove
 * nothing about identity, they only grant read access to someone's data.
 *
 * Each carries its {@link FitnessProviderKind}, which is what decides
 * where the data lands in the client app — Strava's runs in "My Runs",
 * the wearables' readings in "My Health". Adding Whoop later means one
 * more constant here plus one provider class; no existing provider is
 * touched, which is the point of the split.
 */
public enum FitnessProviderType {

    /** Runs and rides. Self-serve app registration at strava.com/settings/api. */
    STRAVA(FitnessProviderKind.ACTIVITY),

    /** Wearable. NOT self-serve — needs an approved Garmin developer-program
     *  application before any credentials exist to test against. */
    GARMIN(FitnessProviderKind.WEARABLE),

    /** Wearable. Self-serve app registration at dev.fitbit.com. */
    FITBIT(FitnessProviderKind.WEARABLE);

    private final FitnessProviderKind kind;

    FitnessProviderType(FitnessProviderKind kind) {
        this.kind = kind;
    }

    public FitnessProviderKind getKind() {
        return kind;
    }
}
