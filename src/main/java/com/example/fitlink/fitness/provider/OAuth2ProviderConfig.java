package com.example.fitlink.fitness.provider;

/**
 * Everything that differs between one OAuth2 provider and the next,
 * expressed as data rather than as another copy of the flow.
 *
 * When this record is enough to describe a new provider, adding it is a
 * config change plus a token-response mapping — which is the test of
 * whether the abstraction actually earned its place.
 */
public record OAuth2ProviderConfig(
        String clientId,
        String clientSecret,
        /** Where the user is sent to consent. */
        String authorizationUrl,
        /** Where codes and refresh tokens are exchanged. */
        String tokenUrl,
        /** Must match what is registered with the provider EXACTLY,
         *  including port — providers reject a mismatch outright, and
         *  it is the single most common cause of a callback that never
         *  arrives. */
        String redirectUri,
        /** Space-separated, in whatever vocabulary the provider uses. */
        String scopes,
        /**
         * True when the provider wants client credentials as HTTP Basic
         * on the token endpoint (Fitbit), false to put them in the form
         * body (Strava). Both are valid OAuth2; providers simply chose
         * differently, and guessing wrong yields an opaque 401.
         */
        boolean useBasicAuthForToken
) {}
