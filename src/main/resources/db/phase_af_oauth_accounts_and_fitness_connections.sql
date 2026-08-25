-- =====================================================================
-- phase_af_oauth_accounts_and_fitness_connections.sql
--
-- Batch 1 integrations, part (a): the two tables that hold third-party
-- identities. Purely additive — nothing existing is altered, so this can
-- be applied before any of the Java lands and the app still boots under
-- ddl-auto=validate.
--
-- WHY TWO TABLES AND NOT ONE. Both look like "a row linking a user to an
-- account at some other company", and the temptation is one `providers`
-- table with a `kind` column. They are different things with different
-- lifetimes and different blast radii:
--
--   oauth_accounts       answers "who is this person?" It is consulted
--                        once, at login, and holds no credential — only
--                        the provider's stable id for the user. Losing
--                        the row means "log in with Google again."
--
--   fitness_connections  answers "what may we read on their behalf?" It
--                        holds live OAuth credentials, needs refreshing
--                        on a schedule, and can rot (a user revokes
--                        access at Strava and we only find out when a
--                        refresh fails). Losing the row means "reconnect
--                        Strava", and leaking one means an attacker can
--                        read someone's location history.
--
-- Merging them would put long-lived secrets in the table the login path
-- touches on every request, and would make "delete my Strava connection"
-- a query that could plausibly delete a login identity. They stay apart.
--
-- WHY provider IS UPPERCASE. Every enum in this codebase is stored via
-- @Enumerated(EnumType.STRING) in uppercase (users.role, users.status,
-- grocery_lists.source). Lowercase 'google' here would be the only enum
-- in the schema that does not round-trip through a Java enum name.
--
-- WHY THERE IS NO provider_kind COLUMN. Strava is a source of runs;
-- Fitbit and Garmin are wearables feeding the health screen. That split
-- is real, but it is a property of the provider, never of the row —
-- every STRAVA row is an activity source, forever. Storing it would let
-- two rows disagree about what Strava is. The kind lives on the Java
-- enum instead.
-- =====================================================================

BEGIN;

-- ── Login identities ─────────────────────────────────────────────────

CREATE TABLE IF NOT EXISTS oauth_accounts (
    id               bigserial PRIMARY KEY,
    user_id          bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider         varchar(20) NOT NULL,
    -- Google's `sub` claim. Stable and immutable for the life of the
    -- Google account, which is exactly why the email is NOT the key —
    -- people change their Gmail address, and reusing a released address
    -- would otherwise hand them someone else's FitLink account.
    provider_user_id varchar(128) NOT NULL,
    -- The address as the provider verified it at link time. Kept for
    -- support ("which Google account is this?") and never used as a
    -- lookup key; users.email remains the account's own address.
    email            varchar(255),
    created_at       timestamp NOT NULL DEFAULT now(),

    CONSTRAINT chk_oauth_accounts_provider CHECK (provider IN ('GOOGLE'))
);

-- The identity lookup that runs on every Google sign-in, and the rule
-- that one Google account cannot be attached to two FitLink users.
CREATE UNIQUE INDEX IF NOT EXISTS uq_oauth_accounts_provider_user
    ON oauth_accounts (provider, provider_user_id);

-- One row per provider per user: a user may not link two Google
-- accounts. Separate from the index above, which stops the reverse.
CREATE UNIQUE INDEX IF NOT EXISTS uq_oauth_accounts_user_provider
    ON oauth_accounts (user_id, provider);

-- ── Fitness data-source connections ──────────────────────────────────

CREATE TABLE IF NOT EXISTS fitness_connections (
    id                      bigserial PRIMARY KEY,
    user_id                 bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider                varchar(20) NOT NULL,
    provider_user_id        varchar(128) NOT NULL,
    -- AES-GCM ciphertext, base64. NOT NULL on both because a connection
    -- without a usable credential is not a connection — the row should
    -- be deleted instead of kept in a half state. See needs_reauth
    -- below for the "credential has gone stale" case, which is
    -- different: there the tokens are still present, just rejected.
    access_token_encrypted  text NOT NULL,
    refresh_token_encrypted text NOT NULL,
    token_expires_at        timestamp NOT NULL,
    -- Space-separated, as every one of these providers returns them.
    scopes                  varchar(500),
    connected_at            timestamp NOT NULL DEFAULT now(),
    -- Set when a refresh attempt is rejected by the provider — the user
    -- revoked access on their side, or the refresh token expired. The
    -- alternative is discovering it inside whatever request needed the
    -- data and failing that request with something unexplainable; this
    -- gives the frontend a state it can render as "reconnect Strava".
    needs_reauth            boolean NOT NULL DEFAULT false,
    -- When the last refresh failed, for support and for backing off.
    last_refresh_error_at   timestamp,

    CONSTRAINT chk_fitness_connections_provider
        CHECK (provider IN ('STRAVA', 'GARMIN', 'FITBIT'))
);

-- One connection per provider per user, as specified. A second Strava
-- account would have no meaning — the runs would merge into one list
-- with no way to tell them apart.
CREATE UNIQUE INDEX IF NOT EXISTS uq_fitness_connections_user_provider
    ON fitness_connections (user_id, provider);

-- Callback lookup: the provider tells us who the user is on THEIR side,
-- and we resolve that back to a row. Not unique — two FitLink users
-- could, in principle, be handed the same provider id only if we ever
-- registered two apps, but more importantly this is a read path, not a
-- constraint.
CREATE INDEX IF NOT EXISTS idx_fitness_connections_provider_user
    ON fitness_connections (provider, provider_user_id);

-- Drives the refresh sweep and the "needs attention" banner.
CREATE INDEX IF NOT EXISTS idx_fitness_connections_expiry
    ON fitness_connections (token_expires_at)
    WHERE needs_reauth = false;

COMMIT;
