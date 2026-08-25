-- =====================================================================
-- phase_ag_oauth_states.sql
--
-- Batch 1 integrations, part (c): CSRF protection for the provider
-- OAuth flows (Strava, Garmin, Fitbit).
--
-- WHAT THE `state` PARAMETER IS ACTUALLY FOR. The provider redirects the
-- user back to us with ?code=...&state=... and we exchange that code for
-- tokens. Without `state`, anyone can send a victim to our callback URL
-- carrying an authorization code minted for the ATTACKER's Strava
-- account; we would dutifully exchange it and attach the attacker's
-- Strava to the victim's FitLink account, so every run the victim
-- records afterwards flows to a stranger. `state` is what proves the
-- callback belongs to a flow this user actually started here.
--
-- WHY A TABLE RATHER THAN A SIGNED, STATELESS TOKEN. An HMAC-signed
-- state is tamper-proof but infinitely REPLAYABLE — the same signed
-- value stays valid until it expires, so a captured callback URL can be
-- fired again and again. Single-use is the property we want, and
-- single-use requires remembering which ones have been spent. That
-- memory has to survive a restart and be shared across instances, which
-- rules out an in-process cache.
--
-- WHY THE TOKEN IS HASHED. Same reasoning as password_reset_tokens: a
-- readable state value in a table (or a leaked backup, or a log line) is
-- enough to complete someone else's OAuth flow while it is still open.
-- We only ever need to recognise one, never to reproduce it.
--
-- WHY user_id IS BOUND HERE AND NOT CARRIED IN THE URL. The callback
-- must be able to answer "whose connection is this?" without trusting
-- anything in the request. Putting the user id in the query string would
-- let a caller point a legitimate code at someone else's account.
-- =====================================================================

BEGIN;

CREATE TABLE IF NOT EXISTS oauth_states (
    id               bigserial PRIMARY KEY,
    -- SHA-256 of the random state value, hex. Never the value itself.
    state_hash       varchar(64) NOT NULL,
    user_id          bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- Which provider's flow this belongs to, so a state issued for
    -- Strava cannot be redeemed at the Fitbit callback.
    provider         varchar(20) NOT NULL,
    -- Short: an OAuth round trip is a few seconds of redirects, and the
    -- window in which a stolen state is useful should be no longer than
    -- the flow itself plus room for a slow consent screen.
    expires_at       timestamp NOT NULL,
    -- Null until redeemed. Set rather than deleted so a replay can be
    -- told apart from a state that never existed — useful when someone
    -- reports a failed connect, and the difference matters in the logs.
    used_at          timestamp,
    created_at       timestamp NOT NULL DEFAULT now(),

    CONSTRAINT chk_oauth_states_provider
        CHECK (provider IN ('STRAVA', 'GARMIN', 'FITBIT'))
);

-- The callback's only lookup, and the guarantee that one state value
-- cannot exist twice.
CREATE UNIQUE INDEX IF NOT EXISTS uq_oauth_states_hash
    ON oauth_states (state_hash);

-- Drives the periodic sweep of expired rows; without it this table only
-- ever grows.
CREATE INDEX IF NOT EXISTS idx_oauth_states_expires
    ON oauth_states (expires_at)
    WHERE used_at IS NULL;

COMMIT;
